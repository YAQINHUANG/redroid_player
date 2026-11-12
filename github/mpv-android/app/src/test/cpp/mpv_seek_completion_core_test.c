#define _GNU_SOURCE
#include <mpv/client.h>
#include <assert.h>
#include <dlfcn.h>
#include <errno.h>
#include <inttypes.h>
#include <limits.h>
#include <math.h>
#include <poll.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

/* 只调用真实公开 API，不链接或模拟核心内部实现。 */
#define API_LIST(X) \
    X(mpv_client_api_version) X(mpv_create) X(mpv_create_client) \
    X(mpv_initialize) X(mpv_set_option_string) X(mpv_command) \
    X(mpv_command_string) X(mpv_command_async) X(mpv_get_property) \
    X(mpv_wait_event) X(mpv_free_node_contents) X(mpv_destroy) \
    X(mpv_terminate_destroy)
#define DECLARE(name) static __typeof__(&name) api_##name;
API_LIST(DECLARE)

static int gate_fd = -1, vo_fd = -1, core_fd = -1;
static bool core_armed, core_released;
static bool causal_mode, production_mode, causal_demux_armed, causal_vo_armed;
static bool causal_demux_released, causal_vo_released;
static void causal_abort(void);
static void vo_receive_pump(void);
static bool failure_cleanup;
DECLARE(mpv_get_property_async)
DECLARE(mpv_request_event)
DECLARE(mpv_abort_async_command)
DECLARE(mpv_command_node_async)
DECLARE(mpv_hook_add)
DECLARE(mpv_hook_continue)
static mpv_handle *player, *other;
static double now(void)
{
    struct timespec value;
    assert(clock_gettime(CLOCK_MONOTONIC, &value) == 0);
    return value.tv_sec + value.tv_nsec / 1e9;
}

static void fail(const char *message, int status)
{
    fprintf(stderr, "%s: %s\n", status == 1 ? "BUSINESS_ASSERTION" : "PREPARATION", message);
    if (!failure_cleanup && (causal_mode || production_mode || vo_fd >= 0)) {
        failure_cleanup = true;
        bool observation = causal_mode;
        causal_mode = production_mode = false;
        causal_abort();
        exit(observation ? 77 : status);
    }
    /* 外部进程预算兜底；失败时不等待可能仍在途的 teardown。 */
    exit(status);
}

static void check(bool ok, const char *message)
{
    if (!ok)
        fail(message, 1);
}

static void prepare(bool ok, const char *message)
{
    if (!ok)
        fail(message, 77);
}

static void command(mpv_handle *client, const char **args)
{
    vo_receive_pump();
    prepare(api_mpv_command(client, args) >= 0, "public command failed");
    vo_receive_pump();
}

static mpv_event *event(mpv_handle *client, double wait)
{
    vo_receive_pump();
    mpv_event *result = api_mpv_wait_event(client, wait);
    vo_receive_pump();
    assert(result);
    prepare(result->event_id != MPV_EVENT_QUEUE_OVERFLOW && result->event_id != MPV_EVENT_SHUTDOWN,
            "event overflow or unexpected shutdown");
    return result;
}

static int64_t load(const char *fixture)
{
    /* FILE_LOADED 必须属于这一次公开 load，不借用上轮事件。 */
    while (event(player, 0)->event_id != MPV_EVENT_NONE) {}
    const char *args[] = {"loadfile", fixture, "replace", NULL};
    command(player, args);
    double until = now() + 8;
    bool started = false;
    int64_t entry = -1;
    unsigned diagnostics = 0, omitted = 0;
    for (;;) {
        if (now() >= until) {
            printf("LOAD_TERMINAL state=TIMEOUT started=%d entry=%" PRId64 " omitted=%u\n",
                   started, entry, omitted);
            fflush(stdout);
            prepare(false, "current load did not reach FILE_LOADED");
        }
        mpv_event *reply = event(player, .01);
        int kind = reply->event_id;
        if (kind != MPV_EVENT_START_FILE && kind != MPV_EVENT_END_FILE &&
            kind != MPV_EVENT_FILE_LOADED)
            continue;
        int64_t observed = -1;
        int reason = -1, error = 0;
        if (kind == MPV_EVENT_START_FILE) {
            mpv_event_start_file *data = reply->data;
            prepare(data && !started, "missing or duplicate fixture START_FILE");
            entry = observed = data->playlist_entry_id;
            started = true;
        } else if (kind == MPV_EVENT_END_FILE) {
            mpv_event_end_file *data = reply->data;
            prepare(data, "missing fixture END_FILE payload");
            observed = data->playlist_entry_id;
            reason = data->reason;
            error = data->error;
        }
        /* 先复制标量再等下一事件；旧 END 不属于本次 load。 */
        if (diagnostics++ < 16)
            printf("LOAD_EVENT event=%d started=%d entry=%" PRId64
                   " observed=%" PRId64 " reason=%d error=%d\n",
                   kind, started, entry, observed, reason, error);
        else
            omitted++;
        if (kind == MPV_EVENT_END_FILE && started && observed == entry) {
            printf("LOAD_TERMINAL state=ENDED entry=%" PRId64
                   " reason=%d error=%d omitted=%u\n", entry, reason, error, omitted);
            fflush(stdout);
            prepare(false, "current fixture load ended before FILE_LOADED");
        }
        if (kind == MPV_EVENT_FILE_LOADED && started) {
            printf("LOAD_TERMINAL state=LOADED entry=%" PRId64 " omitted=%u\n", entry, omitted);
            fflush(stdout);
            break;
        }
    }
    return entry;
}

static void wait_stop_end(int64_t expected_entry)
{
    /* 只认本次 load 的真实停止终态，不以 idle-active 代替卸载完成。 */
    double until = now() + 6;
    unsigned diagnostics = 0, omitted = 0;
    for (;;) {
        double observed_at = now();
        if (observed_at >= until) {
            printf("STOP_BOUNDARY_TERMINAL state=TIMEOUT expected=%" PRId64
                   " observed=-1 reason=-1 error=0 time=%.6f omitted=%u\n",
                   expected_entry, observed_at, omitted);
            fflush(stdout);
            prepare(false, "matching stop END_FILE timed out");
        }
        mpv_event *reply = api_mpv_wait_event(player, .01);
        assert(reply);
        int kind = reply->event_id;
        if (kind != MPV_EVENT_END_FILE && kind != MPV_EVENT_START_FILE &&
            kind != MPV_EVENT_SHUTDOWN && kind != MPV_EVENT_QUEUE_OVERFLOW)
            continue;
        int64_t observed = -1;
        int reason = -1, error = 0;
        bool valid = kind == MPV_EVENT_END_FILE && reply->data;
        if (valid) {
            mpv_event_end_file *data = reply->data;
            observed = data->playlist_entry_id;
            reason = data->reason;
            error = data->error;
        }
        observed_at = now();
        if (diagnostics++ < 16)
            printf("STOP_BOUNDARY_EVENT expected=%" PRId64 " observed=%" PRId64
                   " event=%d reason=%d error=%d time=%.6f\n",
                   expected_entry, observed, kind, reason, error, observed_at);
        else
            omitted++;
        if (!valid || (observed == expected_entry &&
                       (reason != MPV_END_FILE_REASON_STOP || error != 0))) {
            printf("STOP_BOUNDARY_TERMINAL state=INVALID expected=%" PRId64
                   " observed=%" PRId64 " reason=%d error=%d time=%.6f omitted=%u\n",
                   expected_entry, observed, reason, error, observed_at, omitted);
            fflush(stdout);
            prepare(false, "invalid matching stop END_FILE boundary");
        }
        if (observed == expected_entry) {
            printf("STOP_BOUNDARY_READY expected=%" PRId64 " observed=%" PRId64
                   " reason=%d error=%d time=%.6f omitted=%u\n",
                   expected_entry, observed, reason, error, observed_at, omitted);
            fflush(stdout);
            return;
        }
    }
}

static bool position(double target)
{
    double actual = NAN;
    int seeking = 1;
    return api_mpv_get_property(player, "seeking", MPV_FORMAT_FLAG, &seeking) >= 0 && !seeking &&
           api_mpv_get_property(player, "time-pos", MPV_FORMAT_DOUBLE, &actual) >= 0 &&
           isfinite(actual) && fabs(actual - target) < .11;
}

static void wait_position(double target)
{
    double until = now() + 6;
    while (!position(target)) {
        prepare(now() < until, "fixture failed to establish stable target");
        event(player, .01);
    }
}

static int trace(char *phase, double *pts, int *flags, int timeout_ms)
{
    struct pollfd descriptor = {.fd = gate_fd, .events = POLLIN};
    int ready = poll(&descriptor, 1, timeout_ms);
    prepare(ready >= 0, "socket poll failed");
    if (!ready)
        return 0;
    char text[128] = {0};
    ssize_t count = recv(gate_fd, text, sizeof(text) - 1, causal_mode ? MSG_TRUNC : 0);
    prepare(count > 0 && sscanf(text, "%c %lf %d", phase, pts, flags) == 3, "malformed real trace");
    if (causal_mode) {
        int consumed = 0;
        prepare(count < (ssize_t)sizeof(text) &&
                sscanf(text, "%c %lf %d%n", phase, pts, flags, &consumed) == 3 &&
                text[consumed] == '\n' && !text[consumed + 1] && strchr("QPDET", *phase),
                "malformed or truncated causal demux packet");
    }
    printf("TRACE %s", text);
    fflush(stdout);
    prepare(*phase != 'T', "real gate timed out or broke transport");
    return 1;
}

static void drain_trace(void)
{
    char phase;
    double pts;
    int flags;
    while (trace(&phase, &pts, &flags, 0)) {}
}

struct vo_trace {
    char phase;
    uint64_t vo_id, reset_cut, frame_id, owner, incarnation, flags;
    size_t sequence;
};
static uint64_t live_vo_id;

/* 固定 wire-positive 上界 30364；保留全部原件及一次解析结果，不循环覆盖。 */
enum { VO_PACKET_CAPACITY = 32768 };
static struct {
    unsigned char bytes[256];
    ssize_t length;
} vo_packets[VO_PACKET_CAPACITY];
static struct vo_trace vo_evidence[VO_PACKET_CAPACITY];
static size_t vo_received, vo_consumed, vo_evidence_count;
static bool vo_receive_failed;

static void vo_receive_pump(void)
{
    if (vo_fd < 0 || vo_receive_failed)
        return;
    /* 每次最多检查固定容量；只收原始记录，不改解析身份或门控状态。 */
    for (size_t i = 0; i <= VO_PACKET_CAPACITY; i++) {
        struct pollfd fd = {.fd = vo_fd, .events = POLLIN};
        int ready = poll(&fd, 1, 0);
        if (ready < 0 || (ready && (fd.revents & (POLLERR | POLLNVAL)))) {
            vo_receive_failed = true;
            if (!failure_cleanup)
                prepare(false, "VO receive transport failed");
            return;
        }
        if (!ready || !(fd.revents & POLLIN))
            return;
        if (vo_received == VO_PACKET_CAPACITY) {
            vo_receive_failed = true;
            if (!failure_cleanup)
                prepare(false, "VO FIFO full; PREPARATION_NOT_READY");
            return;
        }
        ssize_t length = recv(vo_fd, vo_packets[vo_received].bytes,
                              sizeof(vo_packets[vo_received].bytes) - 1,
                              MSG_DONTWAIT | MSG_TRUNC);
        if (length < 0 && (errno == EAGAIN || errno == EWOULDBLOCK))
            return;
        if (length < 0) {
            vo_receive_failed = true;
            if (!failure_cleanup)
                prepare(false, "VO receive failed");
            return;
        }
        vo_packets[vo_received++].length = length;
        if (vo_received == VO_PACKET_CAPACITY) {
            vo_receive_failed = true;
            if (!failure_cleanup)
                prepare(false, "VO FIFO full; PREPARATION_NOT_READY");
            return;
        }
        if (!length)
            return;
    }
}

static int vo_joint_poll(struct pollfd *fds, nfds_t count, int timeout_ms)
{
    vo_receive_pump();
    int ready = poll(fds, count, vo_consumed < vo_received ? 0 : timeout_ms);
    vo_receive_pump();
    if (ready >= 0 && vo_consumed < vo_received) {
        for (nfds_t i = 0; i < count; i++) {
            if (fds[i].fd == vo_fd) {
                if (!(fds[i].revents & POLLIN))
                    ready++;
                fds[i].revents |= POLLIN;
            }
        }
    }
    return ready;
}

static uint64_t trace_number(const char *text)
{
    prepare(text[0] >= '0' && text[0] <= '9' && !(text[0] == '0' && text[1]),
            "non-canonical numeric VO trace");
    uint64_t result = 0;
    for (const unsigned char *p = (const unsigned char *)text; *p; p++) {
        prepare(*p >= '0' && *p <= '9' && result <= (UINT64_MAX - (*p - '0')) / 10,
                "VO trace integer out of range");
        result = result * 10 + (*p - '0');
    }
    return result;
}

static int vo_trace_read(struct vo_trace *entry, int timeout_ms)
{
    struct pollfd descriptor = {.fd = vo_fd, .events = POLLIN};
    int ready = vo_joint_poll(&descriptor, 1, timeout_ms);
    prepare(ready >= 0, "VO socket poll failed");
    if (vo_consumed == vo_received)
        return 0;
    char packet[256] = {0}, values[6][24];
    size_t sequence = vo_consumed++;
    ssize_t count = vo_packets[sequence].length;
    memcpy(packet, vo_packets[sequence].bytes, sizeof(packet) - 1);
    prepare(count > 0 && count < (ssize_t)sizeof(packet), "VO trace missing or truncated");
    int consumed = 0;
    prepare(sscanf(packet, "%c %23s %23s %23s %23s %23s %23s%n", &entry->phase,
            values[0], values[1], values[2], values[3], values[4], values[5], &consumed) == 7 &&
            packet[consumed] == '\n' && !packet[consumed + 1], "malformed seven-field VO trace");
    uint64_t numbers[6];
    for (int i = 0; i < 6; i++)
        numbers[i] = trace_number(values[i]);
    entry->vo_id = numbers[0];
    entry->reset_cut = numbers[1];
    entry->frame_id = numbers[2];
    entry->owner = numbers[3];
    entry->incarnation = numbers[4];
    entry->flags = numbers[5];
    printf("VO_TRACE %s", packet);
    prepare(strchr("CZQLFdVvKfXxSBRrT", entry->phase) && entry->phase != 'T',
            "VO gate timeout, unknown phase or broken fixture");
    prepare(entry->vo_id && (production_mode || (!entry->owner && !entry->incarnation)) && !(entry->flags & ~UINT64_C(311)),
            "VO trace violates baseline identity/flags contract");
    if (entry->phase == 'C') {
        prepare(!live_vo_id, "overlapping unexpected VO allocation");
        live_vo_id = entry->vo_id;
    } else {
        prepare(live_vo_id == entry->vo_id, "trace belongs to unobserved or stale VO allocation");
        if (entry->phase == 'Z')
            live_vo_id = 0;
    }
    entry->sequence = sequence;
    prepare(vo_evidence_count < VO_PACKET_CAPACITY, "VO evidence capacity exceeded");
    vo_evidence[vo_evidence_count++] = *entry;
    return 1;
}

static void drain_vo_trace(void)
{
    struct vo_trace entry;
    while (vo_trace_read(&entry, 0)) {}
}

static bool same_vo_tuple(struct vo_trace a, struct vo_trace b)
{
    return a.vo_id == b.vo_id && a.reset_cut == b.reset_cut && a.frame_id == b.frame_id &&
           a.owner == b.owner && a.incarnation == b.incarnation;
}

static void ordinary_vo_gate(const char *arm, const char *target, double seconds)
{
    /* 只验证 High V3 的真实锁外调用；没有 owner，不能把 tuple 贴成本请求 B。 */
    drain_vo_trace();
    causal_vo_armed = true;
    causal_vo_released = false;
    prepare(live_vo_id && send(vo_fd, arm, 2, MSG_NOSIGNAL) == 2, "cannot arm independent VO socket");
    const char *args[] = {"seek", target, "absolute+exact", NULL};
    command(other, args);
    struct vo_trace entry, queued = {0}, local = {0}, batch = {0}, requested = {0}, held = {0};
    double until = now() + 1.2;
    bool frame = arm[1] == 'F';
    for (;;) {
        prepare(now() < until, "selected real VO gate not reached; NOT_READY");
        if (!vo_trace_read(&entry, 25))
            continue;
        if (entry.phase == 'Q')
            queued = entry;
        if (entry.phase == 'L')
            local = entry;
        if (entry.phase == 'S')
            requested = entry;
        if (entry.phase == 'B')
            batch = entry;
        if (entry.phase == arm[1] && (entry.flags & 256)) {
            held = entry;
            for (size_t i = 0; i < vo_evidence_count; i++) {
                struct vo_trace prior = vo_evidence[i];
                if (prior.sequence >= held.sequence || !same_vo_tuple(prior, held))
                    continue;
                if (prior.phase == 'Q') queued = prior;
                if (prior.phase == 'L') local = prior;
                if (prior.phase == 'S') requested = prior;
                if (prior.phase == 'B') batch = prior;
            }
            if (frame)
                prepare((entry.flags & 16) && entry.frame_id && same_vo_tuple(queued, entry) &&
                        same_vo_tuple(local, entry) && queued.sequence < local.sequence,
                        "held frame lacks original queue/local tuple");
            else
                prepare((entry.flags & 32) && !entry.frame_id && entry.reset_cut &&
                        same_vo_tuple(batch, entry) && same_vo_tuple(requested, entry) &&
                        requested.sequence < batch.sequence,
                        "held RESET lacks original request/batch cut");
            break;
        }
    }
    /* 先放行原调用，不跨锁等待属性，不让 test gate timeout 冒充根退役。 */
    prepare(send(vo_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release selected VO gate");
    causal_vo_released = true;
    until = now() + 2;
    int next = 0;
    const char *order = frame ? "dVvKf" : "r";
    while (order[next]) {
        prepare(now() < until, "missing actual VO return/cleanup trace");
        if (!vo_trace_read(&entry, 25) || !same_vo_tuple(entry, held))
            continue;
        if (entry.phase == 'd' || entry.phase == 'V' || entry.phase == 'v' ||
            entry.phase == 'K' || entry.phase == 'f' || entry.phase == 'r') {
            prepare(entry.phase == order[next], "real VO driver return/cleanup order mismatch");
            if (entry.phase == 'f') {
                prepare(!(entry.flags & 4), "driver ownership transfer observed; retirement NOT_READY");
                prepare((entry.flags & 2) && !(entry.flags & 1), "actual local cleanup absent or dropped frame");
            }
            next++;
        }
    }
    wait_position(seconds);
    causal_vo_armed = false;
    printf("CASE ordinary_vo_%s REAL_GATE_AND_RETURN_OBSERVED_NO_OWNED_COMPLETION\n", arm);
}

static void ordinary_queued_same_target(void)
{
    const char *initial[] = {"seek", "2", "absolute+exact", NULL};
    command(other, initial);
    wait_position(2);
    /* 先稳定 C 的位置，再观察本轮 B 被同目标 C 覆盖；不以位置推 owner。 */
    drain_trace();
    prepare(send(gate_fd, "A", 1, MSG_NOSIGNAL) == 1, "cannot arm demux socket");
    prepare(api_mpv_command_string(player, "seek 2 absolute+exact; seek 2 absolute+exact") >= 0,
            "ordinary public command list failed");
    int queues = 0, executions = 0;
    double until = now() + 2;
    for (;;) {
        char phase;
        double pts;
        int flags;
        prepare(now() < until && trace(&phase, &pts, &flags, 100),
                "queued B then same-target C trace not reached; test design NOT_READY");
        if (phase == 'Q') {
            prepare(pts == 2, "unexpected queued target");
            queues++;
        } else if (phase == 'P') {
            prepare(queues == 2 && executions == 0 && pts == 2,
                    "Q(B),Q(C),P(C) not reached; do not relabel as business RED");
            executions++;
        } else if (phase == 'D') {
            prepare(queues == 2 && executions == 1, "demux entry lacks causal queue evidence");
            break;
        }
    }
    /* 这里只记录公开提示；若 seeking=true，也不能篡改成预期误判。 */
    bool hint = position(2);
    printf("OBSERVATION public_hint_matches_while_demux_held=%d\n", hint);
    prepare(send(gate_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release real demux gate");
    bool returned = false;
    until = now() + 2;
    while (!returned) {
        char phase;
        double pts;
        int flags;
        prepare(now() < until && trace(&phase, &pts, &flags, 100), "missing actual demux return");
        if (phase == 'P')
            prepare(false, "B and C both executed; required queued replacement not reached");
        returned = phase == 'E';
    }
    wait_position(2);
    printf("CASE ordinary_queued_same_target TRACE_CONFIRMED_COMPLETE_VO_CAUSAL_RED_NOT_READY\n");
}


/* V3 只观察普通命令，不为它们分配生产身份或结清状态。 */
struct causal_log {
    struct vo_trace entries[256];
    int count, records, queues, executions, demux_entries, demux_returns;
    bool seek, restart, submitted, seeking_received, position_received, allow_initial_load;
    int seeking_value;
    double position_value, samples_at;
    uint64_t seeking_id, position_id;
};

static void causal_abort(void)
{
    /* 错误路径每个已 arm 门至多放一次；不再调用可能阻塞的公开 API。 */
    if (causal_demux_armed && !causal_demux_released) {
        causal_demux_released = true;
        send(gate_fd, "R", 1, MSG_NOSIGNAL);
    }
    if (causal_vo_armed && !causal_vo_released) {
        causal_vo_released = true;
        send(vo_fd, "R", 1, MSG_NOSIGNAL);
    }
    if (core_armed && !core_released) {
        core_released = true;
        send(core_fd, "R", 1, MSG_NOSIGNAL);
    }
    double until = now() + 2;
    while (now() < until) {
        struct pollfd fds[] = {{gate_fd, POLLIN, 0}, {vo_fd, POLLIN, 0}};
        if (vo_joint_poll(fds, 2, 10) < 0)
            break;
        for (int i = 0; i < 1; i++) {
            if (!(fds[i].revents & POLLIN))
                continue;
            char packet[256];
            ssize_t size = recv(gate_fd, packet, sizeof(packet), MSG_DONTWAIT);
            if (size > 0)
                printf("ABORT_TRACE channel=%d %.*s", i, (int)size, packet);
        }
    }
    for (size_t i = 0; i < vo_received; i++) {
        ssize_t length = vo_packets[i].length;
        int visible = length > 255 ? 255 : (int)length;
        printf("ABORT_VO_RAW sequence=%zu length=%zd bytes=", i, length);
        for (int j = 0; j < visible; j++)
            printf("%02x", vo_packets[i].bytes[j]);
        printf("\n");
    }
    printf("CAUSAL_PREPARATION_FAILURE businessRED=INVALID teardown=OUTER_RUNNER_REQUIRED\n");
}

static void causal_events(struct causal_log *log, bool active)
{
    for (int client = 0; client < 2; client++) {
        /* 有限泵；持续事件流也不能逃出观察预算。 */
        for (int i = 0; i < 256; i++) {
            mpv_event *reply = event(client ? other : player, 0);
            if (reply->event_id == MPV_EVENT_NONE)
                break;
            prepare(i < 255 && ++log->records <= 256, "event or case record capacity exceeded");
            prepare(reply->event_id != MPV_EVENT_END_FILE &&
                    (reply->event_id != MPV_EVENT_FILE_LOADED || log->allow_initial_load), "unexpected load boundary or EOF");
            if (active && !client && reply->event_id == MPV_EVENT_SEEK) {
                prepare(!log->seek && !log->restart, "extra fresh seek event");
                log->seek = true;
            }
            if (active && !client && reply->event_id == MPV_EVENT_PLAYBACK_RESTART) {
                prepare(log->seek && !log->restart, "restart lacks this case seek");
                log->restart = true;
            }
            if (reply->event_id != MPV_EVENT_GET_PROPERTY_REPLY)
                continue;
            prepare(active && client && log->submitted && reply->error >= 0,
                    "unexpected or failed async property reply");
            mpv_event_property *property = reply->data;
            prepare(property && property->name && property->data, "missing async property payload");
            if (reply->reply_userdata == log->seeking_id) {
                prepare(!log->seeking_received && !strcmp(property->name, "seeking") &&
                        property->format == MPV_FORMAT_FLAG, "wrong seeking reply identity or format");
                log->seeking_value = *(int *)property->data;
                prepare(log->seeking_value == 0 || log->seeking_value == 1, "invalid seeking flag");
                log->seeking_received = true;
                printf("CAUSAL_GET id=%"PRIu64" name=seeking error=%d format=%d value=%d at=%.9f released=%d\n",
                       reply->reply_userdata, reply->error, property->format,
                       log->seeking_value, now(), causal_vo_released);
            } else {
                prepare(reply->reply_userdata == log->position_id && !log->position_received &&
                        !strcmp(property->name, "time-pos") && property->format == MPV_FORMAT_DOUBLE,
                        "wrong time-pos reply identity or format");
                log->position_value = *(double *)property->data;
                prepare(isfinite(log->position_value), "nonfinite async position");
                log->position_received = true;
                printf("CAUSAL_GET id=%"PRIu64" name=time-pos error=%d format=%d value=%.17g at=%.9f released=%d\n",
                       reply->reply_userdata, reply->error, property->format,
                       log->position_value, now(), causal_vo_released);
            }
            /* 值已复制，才允许下一次 wait_event。释放后回复永不补 H。 */
            if (log->seeking_received && log->position_received && !causal_vo_released)
                log->samples_at = now();
        }
    }
}

static void causal_vo_append(struct causal_log *log, struct vo_trace entry)
{
    prepare(!entry.owner && !entry.incarnation, "ordinary observation inherited owned tuple identity");
    prepare(++log->records <= 256 && log->count < 256 && entry.phase != 'Z', "VO record capacity or allocation boundary");
    log->entries[log->count++] = entry;
}

static bool causal_roots_closed(struct causal_log *log, struct vo_trace *boundary)
{
    bool reset = false, frame = false;
    for (int i = 0; i < log->count; i++) {
        struct vo_trace entry = log->entries[i];
        if (entry.phase != 'S' && entry.phase != 'Q' &&
            !(entry.phase == 'L' && (entry.flags & 16)))
            continue;
        bool closed = false;
        for (int j = i + 1; j < log->count; j++) {
            struct vo_trace end = log->entries[j];
            if (!same_vo_tuple(entry, end))
                continue;
            if (entry.phase == 'S' && end.phase == 'r') {
                reset = closed = true;
            } else if (entry.phase != 'S' && end.phase == 'f') {
                prepare((end.flags & 2) && !(end.flags & 5), "initial frame dropped or transferred");
                closed = frame = true;
                *boundary = end;
            } else if (entry.phase == 'Q' && end.phase == 'x') {
                closed = true;
            }
        }
        if (!closed)
            return false;
    }
    if (!reset || !frame)
        return false;
    for (int i = 0; i < log->count; i++)
        if (log->entries[i].phase == 'r' &&
            log->entries[i].reset_cut == boundary->reset_cut)
            return true;
    return false;
}

static struct vo_trace causal_boundary(bool warmup)
{
    printf("CAUSAL_STATE S0_CLEAN_PAUSED_BOUNDARY warmup=%d\n", warmup);
    struct causal_log log = {.allow_initial_load = !warmup};
    if (warmup) {
        const char *args[] = {"seek", "2", "absolute+exact", NULL};
        command(player, args);
    }
    double until = now() + 6;
    struct vo_trace boundary = {0};
    for (;;) {
        prepare(now() < until, "initial finite roots not retired; NOT_READY");
        struct pollfd fds[] = {{gate_fd, POLLIN, 0}, {vo_fd, POLLIN, 0}};
        prepare(vo_joint_poll(fds, 2, 10) >= 0, "initial fair poll failed");
        char phase; double pts; int flags;
        if (trace(&phase, &pts, &flags, 0)) {
            prepare(warmup && pts == 2 && flags == 1, "unexpected initial demux trace");
            if (phase == 'Q') {
                prepare(!log.queues && !log.executions, "extra warmup queue");
                log.queues++;
            } else {
                prepare(phase == 'P' && log.queues == 1 && !log.executions, "invalid warmup execution");
                log.executions++;
            }
        }
        struct vo_trace entry;
        if (vo_trace_read(&entry, 0))
            causal_vo_append(&log, entry);
        causal_events(&log, false);
        if (causal_roots_closed(&log, &boundary) &&
            (!warmup || (log.queues == 1 && log.executions == 1))) {
            if (warmup)
                wait_position(2);
            /* 排尽当前可读消息后重新核对有限根，不靠 sleep 判归属。 */
            while (vo_trace_read(&entry, 0))
                causal_vo_append(&log, entry);
            causal_events(&log, false);
            prepare(!trace(&phase, &pts, &flags, 0), "late initial demux record");
            prepare(causal_roots_closed(&log, &boundary), "initial roots reopened");
            printf("CAUSAL_BOUNDARY warmup=%d vo=%"PRIu64" cut=%"PRIu64" frame=%"PRIu64" records=%d\n",
                   warmup, boundary.vo_id, boundary.reset_cut, boundary.frame_id, log.count);
            return boundary;
        }
    }
}

static void causal_demux(struct causal_log *log)
{
    char phase; double pts; int flags;
    if (!trace(&phase, &pts, &flags, 0))
        return;
    prepare(++log->records <= 256, "case record capacity exceeded");
    if (phase == 'Q') {
        prepare(pts == 2 && flags == 1 && log->queues < 2 && !log->executions,
                "unexpected queue in joint case");
        log->queues++;
    } else if (phase == 'P') {
        prepare(pts == 2 && flags == 1 && log->queues == 2 && !log->executions,
                "joint case lacks exact QQP replacement");
        log->executions++;
    } else if (phase == 'D') {
        prepare(pts == 2 && flags == 32 && log->executions == 1 && !log->demux_entries,
                "unexpected real demux entry");
        log->demux_entries++;
        causal_demux_released = true;
        prepare(send(gate_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release demux once");
    } else {
        prepare(phase == 'E' && pts == 2 && flags == 32 && log->demux_entries == 1 &&
                !log->demux_returns && causal_demux_released, "unexpected real demux return");
        log->demux_returns++;
    }
}

static int causal_tuple_index(struct causal_log *log, struct vo_trace held, char phase)
{
    for (int i = 0; i < log->count; i++)
        if (log->entries[i].phase == phase && same_vo_tuple(log->entries[i], held))
            return i;
    return -1;
}

static bool causal_case(int case_id, const char *arm, struct vo_trace warmup)
{
    printf("CAUSAL_STATE S1_ARM_AND_QUEUE case=%d\n", case_id);
    bool frame = arm[1] == 'F';
    struct causal_log log = {.seeking_id = UINT64_C(0x71000000) + case_id * 2,
                             .position_id = UINT64_C(0x71000001) + case_id * 2};
    causal_demux_armed = causal_vo_armed = false;
    causal_demux_released = causal_vo_released = false;
    causal_vo_armed = true;
    prepare(send(vo_fd, arm, 2, MSG_NOSIGNAL) == 2, "cannot arm joint VO gate");
    causal_demux_armed = true;
    prepare(send(gate_fd, "A", 1, MSG_NOSIGNAL) == 1, "cannot arm joint demux gate");
    prepare(api_mpv_command_string(player, "seek 2 absolute+exact; seek 2 absolute+exact") >= 0,
            "joint command list did not return");
    /* 从此处至两门原返回后，禁止同步 GET 或控制命令。 */
    printf("CAUSAL_STATE S2_FAIR_PUMP_AND_DEMUX_RELEASE case=%d\n", case_id);
    double started = now(), held_at = 0, release_at = 0;
    struct vo_trace held = {0}, entry;
    bool candidate = false, retired = false;
    int next = 0;
    const char *order = frame ? "dVvKf" : "r";
    for (;;) {
        double tick = now();
        prepare(log.executions || tick - started < 2, "queue arrival budget exceeded");
        prepare(held_at || tick - started < 1.2, "VO arrival budget exceeded");
        prepare(!release_at || tick - release_at < 2, "original return budget exceeded");
        struct pollfd fds[] = {{gate_fd, POLLIN, 0}, {vo_fd, POLLIN, 0}};
        prepare(vo_joint_poll(fds, 2, 10) >= 0, "joint fair poll failed");
        causal_demux(&log);
        if (vo_trace_read(&entry, 0)) {
            causal_vo_append(&log, entry);
            prepare(entry.vo_id == warmup.vo_id && entry.phase != 'C', "unexpected VO allocation");
            if (entry.phase == arm[1] && (entry.flags & 256)) {
                prepare(!held_at && entry.reset_cut != warmup.reset_cut &&
                        entry.flags == (frame ? 272 : 288), "held gate is stale or has wrong flags");
                held = entry;
                held_at = now();
                printf("CAUSAL_STATE S3_HELD_AND_FRESH_ASYNC_SAMPLE case=%d\n", case_id);
                int first = causal_tuple_index(&log, held, frame ? 'Q' : 'S');
                int second = causal_tuple_index(&log, held, frame ? 'L' : 'B');
                prepare(first >= 0 && second > first && (frame ?
                        held.frame_id > warmup.frame_id : !held.frame_id), "held gate lacks fresh original roots");
            }
            if (held_at && same_vo_tuple(entry, held) && strchr("dVvKfr", entry.phase)) {
                prepare(causal_vo_released && entry.phase == order[next] && !retired,
                        "original call returned before release or out of order");
                if (entry.phase == 'f')
                    prepare((entry.flags & 2) && !(entry.flags & 5), "frame local retirement invalid");
                next++;
                retired = !order[next];
            }
        }
        causal_events(&log, true);
        if (held_at && !causal_vo_released) {
            if (!log.submitted && now() - held_at < .5 && log.queues == 2 &&
                log.executions == 1 && log.demux_entries == 1 && log.demux_returns == 1 && log.restart) {
                log.submitted = true;
                prepare(api_mpv_get_property_async(other, log.seeking_id, "seeking", MPV_FORMAT_FLAG) >= 0,
                        "seeking async submit failed");
                prepare(api_mpv_get_property_async(other, log.position_id, "time-pos", MPV_FORMAT_DOUBLE) >= 0,
                        "time-pos async submit failed");
            }
            candidate = log.samples_at >= held_at && log.samples_at - held_at <= .5 &&
                        !log.seeking_value && fabs(log.position_value - 2) < .11;
            if (candidate || now() - held_at >= .5) {
                /* 发 R 前排尽已可读 VO 包；提前原返回或 T 会使候选失效。 */
                while (vo_trace_read(&entry, 0)) {
                    causal_vo_append(&log, entry);
                    prepare(!same_vo_tuple(entry, held) || !strchr("dVvKfr", entry.phase),
                            "held original call returned before release");
                }
                printf("CAUSAL_STATE S4_LATCH_AND_RELEASE case=%d\n", case_id);
                release_at = now();
                causal_vo_released = true;
                prepare(send(vo_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release VO once");
            }
        }
        if (retired && log.demux_returns == 1 &&
            (!log.submitted || (log.seeking_received && log.position_received)))
            break;
    }
    printf("CAUSAL_STATE S5_RETURN_AND_TERMINAL case=%d\n", case_id);
    causal_demux_armed = causal_vo_armed = false;
    wait_position(2);
    /* 健康对照之后继续检查有限根，迟到 T 和额外 Q/P 仍使候选失效。 */
    struct vo_trace final_boundary = {0};
    for (;;) {
        struct pollfd fds[] = {{gate_fd, POLLIN, 0}, {vo_fd, POLLIN, 0}};
        prepare(vo_joint_poll(fds, 2, 0) >= 0, "final joint drain failed");
        if (!(fds[0].revents & POLLIN) && !(fds[1].revents & POLLIN) &&
            causal_roots_closed(&log, &final_boundary))
            break;
        prepare(now() - release_at < 2, "case finite roots remain open after release");
        prepare(vo_joint_poll(fds, 2, 10) >= 0, "finite root return poll failed");
        if (fds[0].revents & POLLIN)
            causal_demux(&log);
        if (vo_trace_read(&entry, 0))
            causal_vo_append(&log, entry);
    }
    causal_events(&log, true);
    int resets = 0, queued_frames = 0;
    for (int i = 0; i < log.count; i++) {
        struct vo_trace root = log.entries[i];
        if (root.phase == 'S') {
            resets++;
            prepare(root.reset_cut == held.reset_cut, "extra reset cut in joint case");
        }
        if (root.phase == 'Q') {
            queued_frames++;
            prepare(root.reset_cut == held.reset_cut && root.frame_id > warmup.frame_id,
                    "extra stale queued frame in joint case");
        }
    }
    prepare(resets == 1 && queued_frames == 1, "joint case has extra or missing finite roots");
    printf("CAUSAL_CASE {\"caseId\":%d,\"arm\":\"%s\",\"queues\":%d,\"executions\":%d,"
           "\"demuxEntries\":%d,\"demuxReturns\":%d,\"seek\":%s,\"restart\":%s,"
           "\"sampleCompleteAt\":%.9f,\"releaseAt\":%.9f,\"heldAt\":%.9f,"
           "\"submitted\":%s,\"seekingReceived\":%s,\"positionReceived\":%s,"
           "\"seekingValue\":%d,\"positionValue\":%.17g,\"seekingId\":%"PRIu64",\"positionId\":%"PRIu64","
           "\"originalOrder\":\"%s\",\"allRepliesConsumed\":true,\"healthy\":true,"
           "\"voId\":%"PRIu64",\"resetCut\":%"PRIu64",\"frameId\":%"PRIu64","
           "\"owner\":%"PRIu64",\"incarnation\":%"PRIu64",\"heldFlags\":%"PRIu64",\"candidate\":%s}\n",
           case_id, arm, log.queues, log.executions, log.demux_entries, log.demux_returns,
           log.seek ? "true" : "false", log.restart ? "true" : "false", log.samples_at,
           release_at, held_at, log.submitted ? "true" : "false",
           log.seeking_received ? "true" : "false", log.position_received ? "true" : "false",
           log.seeking_value, log.position_value, log.seeking_id, log.position_id,
           order, held.vo_id, held.reset_cut, held.frame_id, held.owner, held.incarnation, held.flags,
           candidate ? "true" : "false");
    return candidate;
}

enum { PROTOCOL, OUTCOME, OPERATION, EXECUTED, SETTLED, REASON, REQUESTED,
       ACTUAL, LANDING, ACCEPTED, TERMINAL, GENERATION, FIELD_COUNT };
static const char *keys[] = {"protocol", "outcome", "operationId", "executed", "physicalSettled",
    "reason", "requestedSeconds", "actualSeconds", "landing", "acceptedSeekRevision",
    "terminalSeekRevision", "coreLoadGeneration"};
static const char *outcomes[] = {"SUCCEEDED_SETTLED", "SUPERSEDED_SETTLED", "INTERRUPTED_SETTLED",
    "CANCELLED_SETTLED", "FAILED_SETTLED", "NOT_STARTED", "BUSY_NOT_STARTED", "ABORTED_UNSETTLED", "FAILED_UNSETTLED"};
static const char *reasons[] = {"NONE", "BUSY", "INVALID_TARGET", "NO_ACTIVE_LOAD", "NO_SEEK_DOMAIN",
    "ADMISSION_CLOSED", "CLIENT_DESTROYING", "CANCEL_REQUESTED", "OPERATION_ID_EXHAUSTED",
    "SEEK_REVISION_EXHAUSTED", "LOAD_GENERATION_EXHAUSTED", "INTERNAL_ID_EXHAUSTED", "SUPERSEDED",
    "CONTROL_INTERRUPTED", "CONFIGURATION_CHANGED", "TRACK_CHANGED", "DEMUX_SEEK_FAILED", "DECODE_FAILED",
    "OUTPUT_FAILED", "LOAD_REPLACED", "PLAYBACK_ENDED", "STOPPED", "SHUTDOWN", "CORE_ERROR"};
static const uint32_t reason_masks[] = {
    1u << 0, 1u << 12, (1u << 13) | (1u << 14) | (1u << 15), (1u << 6) | (1u << 7),
    (1u << 9) | (1u << 10) | (1u << 11) | (0xffu << 16),
    (0x3ffu << 2), 1u << 1, (1u << 6) | (1u << 7) | (1u << 22),
    (1u << 9) | (1u << 10) | (1u << 11) | (0x3fu << 16) | (1u << 23)
};

static int member(const char *value, const char **values, size_t count)
{
    assert(value);
    for (size_t i = 0; i < count; i++)
        if (!strcmp(value, values[i]))
            return (int)i;
    return -1;
}

static uint64_t decimal(const mpv_node *node, uint64_t maximum)
{
    check(node->format == MPV_FORMAT_STRING && node->u.string &&
          node->u.string[0] >= '1' && node->u.string[0] <= '9', "identity must be canonical decimal string");
    uint64_t value = 0;
    for (const unsigned char *p = (const unsigned char *)node->u.string; *p; p++) {
        check(*p >= '0' && *p <= '9', "identity has non-decimal character");
        unsigned digit = *p - '0';
        check(value <= (maximum - digit) / 10, "identity out of range");
        value = value * 10 + digit;
    }
    return value;
}

struct result {
    uint64_t operation, generation, accepted, terminal;
    int outcome, reason, landing;
    bool executed, settled, actual_present, requested_present;
    double actual, requested;
};
static struct result validate(mpv_node *node, double requested, bool revision_invalid_expected)
{
    check(node->format == MPV_FORMAT_NODE_MAP && node->u.list && node->u.list->num == FIELD_COUNT,
          "result must contain exactly twelve keys");
    mpv_node *field[FIELD_COUNT] = {0};
    for (int i = 0; i < FIELD_COUNT; i++) {
        int key = member(node->u.list->keys[i], keys, FIELD_COUNT);
        check(key >= 0 && !field[key], "unknown or duplicate wire key");
        field[key] = &node->u.list->values[i];
    }
    for (int i = 0; i < FIELD_COUNT; i++)
        check(field[i], "missing wire key");
    int string_keys[] = {PROTOCOL, OUTCOME, REASON, LANDING};
    for (size_t i = 0; i < sizeof(string_keys) / sizeof(string_keys[0]); i++)
        check(field[string_keys[i]]->format == MPV_FORMAT_STRING && field[string_keys[i]]->u.string,
              "wrong string format");
    check(!strcmp(field[PROTOCOL]->u.string, "nasplayer.seek-settled/1"), "wrong protocol");
    int outcome = member(field[OUTCOME]->u.string, outcomes, 9);
    int reason = member(field[REASON]->u.string, reasons, 24);
    check(outcome >= 0 && reason >= 0 && (reason_masks[outcome] & (1u << reason)), "invalid outcome or reason pair");
    for (int key = EXECUTED; key <= SETTLED; key++)
        check(field[key]->format == MPV_FORMAT_FLAG && (field[key]->u.flag == 0 || field[key]->u.flag == 1),
              "boolean requires exact FLAG zero or one");
    for (int key = REQUESTED; key <= ACTUAL; key++) {
        check(field[key]->format == MPV_FORMAT_NONE || field[key]->format == MPV_FORMAT_DOUBLE,
              "seconds requires DOUBLE or NONE");
        if (field[key]->format == MPV_FORMAT_DOUBLE)
            check(isfinite(field[key]->u.double_) && (key != ACTUAL || field[key]->u.double_ != -0x1p63) &&
                  !(field[key]->u.double_ == 0 && signbit(field[key]->u.double_)), "invalid seconds value");
    }
    check(isfinite(requested) ?
          (field[REQUESTED]->format == MPV_FORMAT_DOUBLE && field[REQUESTED]->u.double_ == requested &&
           !(field[REQUESTED]->u.double_ == 0 && signbit(field[REQUESTED]->u.double_))) :
          field[REQUESTED]->format == MPV_FORMAT_NONE, "requested seconds changed or invalid number escaped");
    const char *landings[] = {"POINT", "EOF_LAST_FRAME", "EOF_WITHOUT_FRAME", "NONE"};
    int landing = member(field[LANDING]->u.string, landings, 4);
    check(landing >= 0, "unknown landing");
    struct result value = {.outcome = outcome, .reason = reason, .landing = landing,
        .executed = field[EXECUTED]->u.flag, .settled = field[SETTLED]->u.flag,
        .actual_present = field[ACTUAL]->format == MPV_FORMAT_DOUBLE,
        .requested_present = field[REQUESTED]->format == MPV_FORMAT_DOUBLE,
        .requested = requested,
        .actual = field[ACTUAL]->format == MPV_FORMAT_DOUBLE ? field[ACTUAL]->u.double_ : NAN};
    bool rejected = outcome == 5 || outcome == 6;
    int identities[] = {OPERATION, ACCEPTED, TERMINAL, GENERATION};
    for (size_t i = 0; i < 4; i++) {
        int key = identities[i];
        if (rejected)
            check(field[key]->format == MPV_FORMAT_NONE, "rejected request must not borrow identity");
        else if (key != TERMINAL || field[key]->format != MPV_FORMAT_NONE)
            decimal(field[key], key == GENERATION ? INT64_MAX : UINT64_MAX);
    }
    check(field[SETTLED]->u.flag == (outcome < 7), "outcome contradicts physicalSettled");
    if (rejected)
        check(!field[EXECUTED]->u.flag && field[ACTUAL]->format == MPV_FORMAT_NONE && landing == 3,
              "rejected request has owned work or landing");
    else {
        value.operation = decimal(field[OPERATION], UINT64_MAX);
        value.generation = decimal(field[GENERATION], INT64_MAX);
        value.accepted = decimal(field[ACCEPTED], UINT64_MAX);
        if (field[TERMINAL]->format != MPV_FORMAT_NONE) {
            value.terminal = decimal(field[TERMINAL], UINT64_MAX);
            check(value.terminal >= value.accepted, "terminal revision predates admission");
        }
    }
    if (!rejected) {
        if (revision_invalid_expected)
            check(outcome != 0 && field[TERMINAL]->format == MPV_FORMAT_NONE,
                  "explicit revision-exhaustion case must retain NONE terminal revision");
        else
            check(value.terminal && value.terminal >= value.accepted,
                  "accepted case without revision exhaustion requires current terminal revision");
    }
    if (outcome == 0)
        check(field[EXECUTED]->u.flag && value.terminal && field[ACTUAL]->format == MPV_FORMAT_DOUBLE &&
              field[ACTUAL]->u.double_ >= 0 && (landing == 0 || landing == 1), "success lacks real result fields");
    else
        check(landing == 3 || landing == 2, "non-success borrowed point landing");
    return value;
}

static bool capability(void)
{
    mpv_node commands = {0};
    prepare(api_mpv_get_property(player, "command-list", MPV_FORMAT_NODE, &commands) >= 0,
            "cannot inspect real command-list");
    bool found = false;
    if (commands.format == MPV_FORMAT_NODE_ARRAY) {
        for (int i = 0; i < commands.u.list->num; i++) {
            mpv_node *entry = &commands.u.list->values[i];
            if (entry->format != MPV_FORMAT_NODE_MAP)
                continue;
            for (int j = 0; j < entry->u.list->num; j++)
                if (!strcmp(entry->u.list->keys[j], "name") && entry->u.list->values[j].format == MPV_FORMAT_STRING &&
                    !strcmp(entry->u.list->values[j].u.string, "nasplayer-seek-settled-v1"))
                    found = true;
        }
    }
    api_mpv_free_node_contents(&commands);
    return found;
}

static struct result seek_result(mpv_handle *client, uint64_t userdata, const char *target, double requested)
{
    const char *args[] = {"nasplayer-seek-settled-v1", target, NULL};
    /* userdata 在 submit 前分配；wait_event 的下一次调用前读完 result。 */
    prepare(api_mpv_command_async(client, userdata, args) >= 0, "async submit failed; not business RED");
    double until = now() + 6;
    struct result value = {0};
    bool received = false;
    while (!received) {
        prepare(now() < until, "structured reply unavailable within fixture budget");
        mpv_event *reply = event(client, .01);
        if (reply->event_id != MPV_EVENT_COMMAND_REPLY)
            continue;
        check(reply->reply_userdata == userdata, "reply has wrong original userdata");
        /* 能力已确认且本次提交已受理；此处运输合同违例就是协议断言失败。 */
        fprintf(stdout, "REPLY event=%d error=%d userdata=%" PRIu64 " payload=%d\n",
                reply->event_id, reply->error, reply->reply_userdata, reply->data != NULL);
        check(reply->error == 0 && reply->data,
              "confirmed protocol command returned nonzero error or absent payload after accepted submit");
        value = validate(&((mpv_event_command *)reply->data)->result, requested, false);
        received = true;
    }
    /* 有界窗口仅检查已观察的重复，不冒称未来永无回复。 */
    until = now() + .1;
    while (now() < until) {
        mpv_event *reply = event(client, .01);
        check(reply->event_id != MPV_EVENT_COMMAND_REPLY || reply->reply_userdata != userdata,
              "duplicate reply within observation window");
    }
    return value;
}


/* 分组只控制测试调度，不给生产命令添加参数或新公开协议。 */
static const char *production_group;
static bool counter_active;
static int matrix_pass, matrix_not_run;
static uint64_t production_userdata = UINT64_C(0x9000000000000000);

static void matrix_case(const char *id, const char *status, const char *evidence)
{
    prepare(!strchr(id, '"') && !strchr(evidence, '"'), "unsafe matrix record text");
    printf("MATRIX_CASE {\"id\":\"%s\",\"status\":\"%s\",\"evidence\":\"%s\"}\n",
           id, status, evidence);
    if (!strcmp(status, "PASS"))
        matrix_pass++;
    else
        matrix_not_run++;
}

static uint64_t production_submit(mpv_handle *client, const char *target)
{
    prepare(production_userdata < UINT64_MAX, "test userdata exhausted");
    uint64_t userdata = ++production_userdata;
    const char *args[] = {"nasplayer-seek-settled-v1", target, NULL};
    prepare(api_mpv_command_async(client, userdata, args) >= 0, "real production async submit rejected");
    printf("PRODUCTION_SUBMIT userdata=%"PRIu64" target=%s\n", userdata, target);
    return userdata;
}

static struct result production_reply(mpv_handle *client, uint64_t userdata, double target)
{
    double until = now() + 6;
    for (;;) {
        prepare(now() < until, "production reply unavailable within original budget");
        mpv_event *reply = event(client, .01);
        if (reply->event_id != MPV_EVENT_COMMAND_REPLY)
            continue;
        check(reply->reply_userdata == userdata && reply->error == 0 && reply->data,
              "production reply identity or transport failed");
        struct result value = validate(&((mpv_event_command *)reply->data)->result, target, false);
        printf("PRODUCTION_REPLY userdata=%"PRIu64" operation=%"PRIu64" generation=%"PRIu64
               " accepted=%"PRIu64" terminal=%"PRIu64" outcome=%s reason=%s executed=%d settled=%d\n",
               userdata, value.operation, value.generation, value.accepted, value.terminal,
               outcomes[value.outcome], reasons[value.reason], value.executed, value.settled);
        /* 先复制 schema 字段；此函数不跨 wait_event 保留 event/node 指针。 */
        return value;
    }
}

static void production_unique(mpv_handle *client, uint64_t userdata)
{
    double until = now() + .1;
    while (now() < until) {
        mpv_event *reply = event(client, .01);
        check(reply->event_id != MPV_EVENT_COMMAND_REPLY || reply->reply_userdata != userdata,
              "second production reply observed");
    }
}

static struct result production_seek(mpv_handle *client, const char *target, double seconds)
{
    uint64_t userdata = production_submit(client, target);
    struct result value = production_reply(client, userdata, seconds);
    production_unique(client, userdata);
    drain_vo_trace();
    return value;
}

static void production_success_at(struct result value, double expected_actual, int expected_landing)
{
    check(value.outcome == 0 && value.reason == 0 && value.executed && value.settled &&
          value.operation && value.generation && value.accepted && value.terminal && value.actual_present &&
          value.landing == expected_landing && isfinite(expected_actual) &&
          fabs(value.actual - expected_actual) < .11,
          "healthy owned seek lacks original target landing or complete success");
}

static void production_success(struct result value)
{
    production_success_at(value, value.requested, 0);
}


struct production_gate {
    uint64_t userdata;
    double target;
    bool replied, seek, restart, allow_load_boundary, loaded, control_replied;
    uint64_t control_userdata;
    struct result result;
    struct vo_trace held;
    bool demux_held, demux_returned, vo_held, released, retired;
    int next, queues, executions;
    const char *arm;
};

static void production_gate_events(struct production_gate *gate)
{
    for (int client = 0; client < 2; client++) {
        for (int count = 0; count < 256; count++) {
            mpv_event *reply = event(client ? other : player, 0);
            if (reply->event_id == MPV_EVENT_NONE)
                break;
            prepare(count < 255, "production event capacity exceeded");
            prepare(gate->allow_load_boundary || (reply->event_id != MPV_EVENT_FILE_LOADED &&
                    reply->event_id != MPV_EVENT_END_FILE), "unexpected gate load boundary");
            if (!client && reply->event_id == MPV_EVENT_FILE_LOADED)
                gate->loaded = true;
            if (!client && reply->event_id == MPV_EVENT_SEEK)
                gate->seek = true;
            if (!client && reply->event_id == MPV_EVENT_PLAYBACK_RESTART && gate->seek)
                gate->restart = true;
            if (reply->event_id != MPV_EVENT_COMMAND_REPLY)
                continue;
            if (client && gate->control_userdata && reply->reply_userdata == gate->control_userdata) {
                check(!gate->control_replied && reply->error == 0, "load control transport failed or duplicate reply");
                gate->control_replied = true;
                continue;
            }
            check(!client && reply->reply_userdata == gate->userdata && !gate->replied &&
                  reply->error == 0 && reply->data, "gate reply wrong client userdata or duplicate transport");
            gate->result = validate(&((mpv_event_command *)reply->data)->result, gate->target, counter_active);
            gate->replied = true;
            printf("PRODUCTION_GATE_REPLY userdata=%"PRIu64" outcome=%s physical=%d released=%d\n",
                   gate->userdata, outcomes[gate->result.outcome], gate->result.settled, gate->released);
            if (!gate->released && (gate->vo_held || gate->demux_held))
                check(!gate->result.settled && gate->result.outcome != 0,
                      "owned physical root still held but result claimed settlement or success");
        }
    }
}

static void production_gate_pump(struct production_gate *gate)
{
    struct pollfd fds[] = {{gate_fd, POLLIN, 0}, {vo_fd, POLLIN, 0}};
    prepare(vo_joint_poll(fds, 2, 10) >= 0, "production fair gate poll failed");
    char phase; double pts; int flags;
    if (trace(&phase, &pts, &flags, 0)) {
        if (phase == 'Q')
            gate->queues++;
        else if (phase == 'P')
            gate->executions++;
        else if (phase == 'D')
            gate->demux_held = true;
        else {
            prepare(phase == 'E', "unexpected production demux trace");
            gate->demux_returned = true;
        }
    }
    struct vo_trace entry;
    if (vo_trace_read(&entry, 0)) {
        if (gate->arm && entry.phase == gate->arm[1] && (entry.flags & 256)) {
            prepare(!gate->vo_held && entry.owner && entry.incarnation &&
                    entry.flags == (gate->arm[1] == 'F' ? 272 : 288),
                    "held production VO lacks exact owned tuple");
            gate->held = entry;
            gate->vo_held = true;
        }
        if (gate->vo_held && same_vo_tuple(entry, gate->held) && strchr("dVvKfr", entry.phase)) {
            const char *order = gate->arm[1] == 'F' ? "dVvKf" : "r";
            check(gate->released && !gate->retired && entry.owner == gate->held.owner &&
                  entry.incarnation == gate->held.incarnation && entry.phase == order[gate->next],
                  "owned original return missing release or changed tuple order");
            if (entry.phase == 'f')
                check((entry.flags & 2) && !(entry.flags & 5), "owned local first frame did not retire");
            gate->next++;
            gate->retired = !order[gate->next];
        }
    }
    production_gate_events(gate);
}

static void production_gate_drain(void)
{
    drain_trace();
    drain_vo_trace();
    for (int client = 0; client < 2; client++) {
        int count = 0;
        while (event(client ? other : player, 0)->event_id != MPV_EVENT_NONE)
            prepare(++count < 256, "production initial event queue not finite");
    }
}

static void production_release_vo(struct production_gate *gate)
{
    prepare(!gate->released && gate->vo_held, "duplicate or unobserved VO release");
    gate->released = causal_vo_released = true;
    prepare(send(vo_fd, "R", 1, MSG_NOSIGNAL) == 1, "production VO release failed");
}

/* 只用于 lifecycle 四条恢复路径；原始 VO 读序不排序、不合成。 */
struct lifecycle_barrier {
    struct vo_trace entries[256], held, queued;
    int count, action_index, release_index;
    double armed_at, submitted_at, hard_deadline;
    const char *arm;
};

static bool lifecycle_tuple(struct vo_trace a, struct vo_trace b)
{
    return same_vo_tuple(a, b) && a.owner == b.owner && a.incarnation == b.incarnation;
}

static void lifecycle_read(struct lifecycle_barrier *barrier, struct production_gate *gate)
{
    struct vo_trace entry;
    if (vo_trace_read(&entry, 10)) {
        prepare(barrier->count < 256, "PREPARATION_NOT_READY lifecycle trace capacity");
        barrier->entries[barrier->count++] = entry;
        if (entry.phase == barrier->arm[1] && (entry.flags & 256)) {
            prepare(!barrier->held.vo_id && entry.reset_cut && entry.owner && entry.incarnation &&
                    entry.flags == (barrier->arm[1] == 'F' ? 272 : 288) &&
                    (barrier->arm[1] == 'F' ? entry.frame_id != 0 : entry.frame_id == 0),
                    "PREPARATION_NOT_READY lifecycle held identity or flags");
            barrier->held = entry;
            if (gate) {
                gate->held = entry;
                gate->vo_held = true;
            }
        }
    }
    if (gate)
        production_gate_events(gate);
}

static bool lifecycle_ready(struct lifecycle_barrier *barrier)
{
    if (!barrier->held.vo_id)
        return false;
    struct vo_trace held = barrier->held;
    int queued = -1, local = -1, physical = -1;
    for (int i = 0; i < barrier->count; i++) {
        struct vo_trace entry = barrier->entries[i];
        if (entry.phase == barrier->arm[1] && lifecycle_tuple(entry, held) && (entry.flags & 256))
            physical = i;
        if (entry.phase == 'Q' && entry.vo_id == held.vo_id && entry.reset_cut == held.reset_cut &&
            entry.owner == held.owner && entry.incarnation == held.incarnation && entry.frame_id &&
            (barrier->arm[1] == 'R' || entry.frame_id == held.frame_id)) {
            prepare(queued < 0 && entry.flags == 16, "PREPARATION_NOT_READY lifecycle Q identity or duplicate");
            queued = i;
            barrier->queued = entry;
        }
        if (entry.phase == 'L' && lifecycle_tuple(entry, held)) {
            prepare(local < 0 && entry.flags == 16, "PREPARATION_NOT_READY lifecycle L identity or duplicate");
            local = i;
        }
    }
    if (barrier->arm[1] == 'R')
        return queued >= 0 && physical >= 0;
    return queued >= 0 && local > queued && physical > local;
}

static void lifecycle_arm(struct lifecycle_barrier *barrier, struct production_gate *gate,
                          mpv_handle *client, const char *arm)
{
    barrier->arm = arm;
    causal_vo_armed = true;
    causal_vo_released = false;
    barrier->armed_at = now();
    barrier->hard_deadline = barrier->armed_at + 2.0;
    printf("LIFECYCLE_ARM arm=%s armedAt=%.9f hardDeadline=%.9f\n",
           arm, barrier->armed_at, barrier->hard_deadline);
    prepare(send(vo_fd, arm, 2, MSG_NOSIGNAL) == 2, "PREPARATION_NOT_READY cannot arm lifecycle gate");
    gate->userdata = production_submit(client, "3");
    barrier->submitted_at = now();
    double ready_deadline = fmin(barrier->submitted_at + 1.2, barrier->armed_at + 1.3);
    while (!lifecycle_ready(barrier)) {
        prepare(now() < ready_deadline, "PREPARATION_NOT_READY lifecycle Q and physical gate deadline");
        lifecycle_read(barrier, client == player ? gate : NULL);
        prepare(!gate->replied, "PREPARATION_NOT_READY original reply preceded held gate");
    }
    double ready_at = now();
    printf("LIFECYCLE_READY arm=%s submittedAt=%.9f readyAt=%.9f readyDeadline=%.9f "
           "reserve=%.9f vo=%"PRIu64" cut=%"PRIu64" frame=%"PRIu64" owner=%"PRIu64" incarnation=%"PRIu64"\n",
           arm, barrier->submitted_at, ready_at, ready_deadline, barrier->hard_deadline - ready_at,
           barrier->queued.vo_id, barrier->queued.reset_cut, barrier->queued.frame_id,
           barrier->queued.owner, barrier->queued.incarnation);
    prepare(ready_at < ready_deadline && barrier->hard_deadline - ready_at >= .7,
            "PREPARATION_NOT_READY lifecycle release reserve");
}

static void lifecycle_action(struct lifecycle_barrier *barrier)
{
    double action_at = now();
    prepare(barrier->hard_deadline - action_at >= .7,
            "PREPARATION_NOT_READY lifecycle action lacks release reserve");
    barrier->action_index = barrier->count;
    printf("LIFECYCLE_ACTION at=%.9f traceIndex=%d hardDeadline=%.9f\n",
           action_at, barrier->action_index, barrier->hard_deadline);
}

static void lifecycle_release(struct lifecycle_barrier *barrier)
{
    prepare(now() < barrier->hard_deadline, "PREPARATION_NOT_READY lifecycle release deadline");
    barrier->release_index = barrier->count;
    causal_vo_released = true;
    prepare(send(vo_fd, "R", 1, MSG_NOSIGNAL) == 1, "PREPARATION_NOT_READY lifecycle release failed");
    double released_at = now();
    printf("LIFECYCLE_RELEASE at=%.9f traceIndex=%d hardDeadline=%.9f\n",
           released_at, barrier->release_index, barrier->hard_deadline);
    prepare(released_at < barrier->hard_deadline, "PREPARATION_NOT_READY lifecycle release was late");
}

static bool lifecycle_complete(struct lifecycle_barrier *barrier)
{
    const char *order = "QLFdVvKf";
    int next = 0, local_index = -1, reset_index = -1;
    for (int i = 0; i < barrier->count; i++) {
        struct vo_trace entry = barrier->entries[i];
        if (barrier->arm[1] == 'R' && lifecycle_tuple(entry, barrier->held) && entry.phase == 'r') {
            check(reset_index < 0 && i >= barrier->release_index && entry.flags == 32, "lifecycle reset returned before release or twice");
            reset_index = i;
        }
        if (!lifecycle_tuple(entry, barrier->queued) || !strchr(order, entry.phase))
            continue;
        check(order[next] && entry.phase == order[next], "lifecycle original frame trace order or duplicate");
        if (entry.phase == 'Q')
            check(i < barrier->action_index && entry.flags == 16, "lifecycle Q not observed before action");
        if (entry.phase == 'L') {
            local_index = i;
            check(entry.flags == 16, "lifecycle L flags changed");
        }
        if (entry.phase == 'F')
            check(entry.flags == (barrier->arm[1] == 'F' ? 272 : 16) &&
                  (barrier->arm[1] != 'F' || i < barrier->action_index), "lifecycle F gate flags or order changed");
        if (strchr("dVvKf", entry.phase))
            check(i >= barrier->release_index, "lifecycle frame returned before release");
        if (entry.phase == 'f')
            check((entry.flags & 2) && !(entry.flags & 5), "lifecycle frame not locally retired");
        next++;
    }
    if (barrier->arm[1] == 'R' && local_index >= 0)
        check(reset_index >= 0 && reset_index < local_index, "lifecycle original reset r must precede frame L");
    return !order[next] && (barrier->arm[1] == 'F' || reset_index >= 0);
}

static void lifecycle_baseline(struct result baseline)
{
    prepare(baseline.outcome == 0 && baseline.reason == 0 && baseline.executed && baseline.settled &&
            baseline.operation && baseline.generation && baseline.actual_present && baseline.requested_present &&
            baseline.requested == 2 && baseline.landing == 0 && isfinite(baseline.actual) &&
            fabs(baseline.actual - 2) < .11 && baseline.accepted && baseline.accepted == baseline.terminal &&
            baseline.accepted <= UINT64_MAX - 2 && baseline.operation <= UINT64_MAX - 2,
            "PREPARATION_NOT_READY lifecycle healthy baseline or identity reserve");
    production_success(baseline);
    printf("LIFECYCLE_BASELINE operation=%"PRIu64" generation=%"PRIu64" accepted=%"PRIu64" terminal=%"PRIu64"\n",
           baseline.operation, baseline.generation, baseline.accepted, baseline.terminal);
}

static void lifecycle_recover(struct result baseline, struct vo_trace held, uint64_t expected_accepted)
{
    /* 同一单调窗口，不插入普通seek/refresh/loadfile；每次最多一条真实异步命令。 */
    double started = now(), deadline = started + 8;
    int completed_busy = 0;
    prepare(held.owner && held.owner < UINT64_MAX, "PREPARATION_NOT_READY recovery operation reserve");
    for (int probe = 1; probe <= 8; probe++) {
        if (deadline - now() < .6)
            break;
        uint64_t userdata = production_submit(other, "2");
        double reply_deadline = fmin(now() + .5, deadline - .1);
        struct result value = {0};
        bool replied = false;
        while (!replied) {
            if (now() >= reply_deadline) {
                printf("RECOVERY_STATUS status=REPLY_WINDOW_EXPIRED_UNKNOWN probe=%d userdata=%"PRIu64"\n", probe, userdata);
                fail("REPLY_WINDOW_EXPIRED_UNKNOWN recovery command outcome unknown", 77);
            }
            mpv_event *reply = event(other, fmin(.01, fmax(0, reply_deadline - now())));
            if (now() > reply_deadline) {
                printf("RECOVERY_STATUS status=REPLY_WINDOW_EXPIRED_UNKNOWN probe=%d userdata=%"PRIu64"\n", probe, userdata);
                fail("REPLY_WINDOW_EXPIRED_UNKNOWN reply observation was late", 77);
            }
            if (reply->event_id != MPV_EVENT_COMMAND_REPLY)
                continue;
            printf("RECOVERY_STAGE phase=WIRE_VALIDATE_BEGIN probe=%d userdata=%"PRIu64"\n", probe, userdata);
            check(reply->reply_userdata == userdata, "recovery wire reply userdata mismatch");
            if (reply->error) {
                printf("RECOVERY_STATUS status=TRANSPORT_ERROR probe=%d userdata=%"PRIu64" error=%d\n",
                       probe, userdata, reply->error);
                fail("RECOVERY_TRANSPORT_ERROR nonzero command reply error", 1);
            }
            check(reply->data, "recovery wire payload absent");
            value = validate(&((mpv_event_command *)reply->data)->result, 2, false);
            printf("RECOVERY_STAGE phase=WIRE_VALIDATE_END probe=%d userdata=%"PRIu64"\n", probe, userdata);
            replied = true;
        }
        printf("RECOVERY_PROBE probe=%d userdata=%"PRIu64" elapsed=%.9f outcome=%s reason=%s "
               "operation=%"PRIu64" generation=%"PRIu64" accepted=%"PRIu64" terminal=%"PRIu64
               " executed=%d settled=%d requested=%.9f actual=%.9f landing=%d\n",
               probe, userdata, now() - started, outcomes[value.outcome], reasons[value.reason],
               value.operation, value.generation, value.accepted, value.terminal,
               value.executed, value.settled, value.requested, value.actual, value.landing);
        double unique_deadline = now() + .1;
        if (unique_deadline > deadline) {
            printf("RECOVERY_STATUS status=REPLY_WINDOW_EXPIRED_UNKNOWN probe=%d userdata=%"PRIu64"\n", probe, userdata);
            fail("REPLY_WINDOW_EXPIRED_UNKNOWN unique reply window incomplete", 77);
        }
        printf("RECOVERY_STAGE phase=UNIQUE_REPLY_BEGIN probe=%d userdata=%"PRIu64"\n", probe, userdata);
        while (now() < unique_deadline) {
            mpv_event *reply = event(other, fmin(.01, fmax(0, unique_deadline - now())));
            check(reply->event_id != MPV_EVENT_COMMAND_REPLY,
                  "recovery duplicate or unrelated reply within unique reply window");
        }
        printf("RECOVERY_STAGE phase=UNIQUE_REPLY_END probe=%d userdata=%"PRIu64"\n", probe, userdata);
        /* 唯一回复窗的最后一次wait也可能迟醒；越过总窗不能改判成功或BUSY候选。 */
        if (now() >= deadline) {
            printf("RECOVERY_STATUS status=REPLY_WINDOW_EXPIRED_UNKNOWN probe=%d userdata=%"PRIu64"\n", probe, userdata);
            fail("REPLY_WINDOW_EXPIRED_UNKNOWN total window expired after unique reply observation", 77);
        }
        if (value.outcome == 6) {
            printf("RECOVERY_STAGE phase=BUSY_FIELDS_BEGIN probe=%d userdata=%"PRIu64"\n", probe, userdata);
            check(value.reason == 1 && !value.operation && !value.generation && !value.accepted && !value.terminal &&
                  !value.executed && value.settled && value.requested_present && value.requested == 2 &&
                  !value.actual_present && value.landing == 3, "recovery BUSY violates frozen twelve-key contract");
            printf("RECOVERY_STAGE phase=BUSY_FIELDS_END probe=%d userdata=%"PRIu64"\n", probe, userdata);
            completed_busy++;
            continue;
        }
        /* 首个非BUSY立即验证，合法非成功终态也不能继续探测洗成成功。 */
        if (value.outcome != 0) {
            printf("RECOVERY_STATUS status=UNEXPECTED_NONBUSY_TERMINAL probe=%d userdata=%"PRIu64" outcome=%s\n",
                   probe, userdata, outcomes[value.outcome]);
            fail("UNEXPECTED_NONBUSY_TERMINAL recovery returned a valid non-success terminal", 1);
        }
        printf("RECOVERY_STAGE phase=SUCCESS_FIELDS_BEGIN probe=%d userdata=%"PRIu64"\n", probe, userdata);
        production_success(value);
        check(value.requested_present && value.requested == 2 && value.operation == held.owner + 1 &&
              value.accepted == expected_accepted && value.generation == baseline.generation &&
              value.terminal >= value.accepted, "recovery consumed BUSY identity or broke baseline continuity");
        printf("RECOVERY_STAGE phase=SUCCESS_FIELDS_END probe=%d userdata=%"PRIu64"\n", probe, userdata);
        if (now() >= deadline) {
            printf("RECOVERY_STATUS status=REPLY_WINDOW_EXPIRED_UNKNOWN probe=%d userdata=%"PRIu64"\n", probe, userdata);
            fail("REPLY_WINDOW_EXPIRED_UNKNOWN total window expired before success", 77);
        }
        printf("RECOVERY_STATUS status=SUCCESS probe=%d userdata=%"PRIu64"\n", probe, userdata);
        return;
    }
    if (!completed_busy) {
        printf("RECOVERY_STATUS status=REPLY_WINDOW_EXPIRED_UNKNOWN probe=0 userdata=0\n");
        fail("REPLY_WINDOW_EXPIRED_UNKNOWN no complete probe within total window", 77);
    }
    printf("RECOVERY_STATUS status=RECOVERY_BUSY_CANDIDATE elapsed=%.9f\n", now() - started);
    fail("RECOVERY_BUSY_CANDIDATE fixed admission window exhausted", 77);
}

static void production_lifecycle_abort(const char *arm)
{
    struct result baseline = production_seek(player, "2", 2);
    lifecycle_baseline(baseline);
    wait_position(2);
    production_gate_drain();
    struct production_gate gate = {.target = 3, .arm = arm};
    struct lifecycle_barrier barrier = {0};
    lifecycle_arm(&barrier, &gate, player, arm);
    prepare(barrier.held.owner < UINT64_MAX, "PREPARATION_NOT_READY abort operation reserve");
    lifecycle_action(&barrier);
    api_mpv_abort_async_command(player, gate.userdata);
    double until = now() + .1;
    while (now() < until)
        lifecycle_read(&barrier, &gate);
    check(gate.replied && gate.result.outcome == 7 && !gate.result.settled,
          "explicit abort failed to release reservation with ABORTED_UNSETTLED while root held");
    prepare(gate.result.operation == barrier.held.owner && gate.result.accepted == baseline.accepted + 1,
            "PREPARATION_NOT_READY abort gate baseline continuity");
    lifecycle_release(&barrier);
    gate.released = true;
    until = now() + 2;
    while (!lifecycle_complete(&barrier)) {
        prepare(now() < until, "PREPARATION_NOT_READY complete abort original frame trace unavailable");
        lifecycle_read(&barrier, &gate);
    }
    check(gate.result.executed, "aborted original B did not execute");
    causal_vo_armed = false;
    production_unique(player, gate.userdata);
    lifecycle_recover(baseline, barrier.held, gate.result.accepted + 1);
    production_unique(player, gate.userdata);
    matrix_case(arm[1] == 'F' ? "ABORT_RUNNING_FRAME" : "ABORT_RUNNING_RESET", "PASS",
                "original Q and held gate before abort; complete original trace; bounded public admission recovery");
}

static void production_vo_case(const char *arm, bool interrupt, bool abort_request)
{
    if (abort_request) {
        production_lifecycle_abort(arm);
        return;
    }
    /* 已接纳 B 自己的根与普通 C 的活动必须分开。 */
    if (!counter_active) {
        production_success(production_seek(player, "2", 2));
        wait_position(2);
    }
    production_gate_drain();
    struct production_gate gate = {.target = 3, .arm = arm};
    causal_vo_armed = true;
    causal_vo_released = false;
    prepare(send(vo_fd, arm, 2, MSG_NOSIGNAL) == 2, "cannot arm owned VO case");
    gate.userdata = production_submit(player, "3");
    double until = now() + 1.2;
    while (!gate.vo_held) {
        prepare(now() < until, "owned VO gate not reached");
        production_gate_pump(&gate);
        check(!gate.replied, "owned request completed before selected physical gate reached");
    }
    uint64_t owner = gate.held.owner, incarnation = gate.held.incarnation;
    if (interrupt) {
        const char *args[] = {"seek", "2", "absolute+exact", NULL};
        command(other, args);
    }
    /* 有界持门观察；不做同步 GET，也不使用等待时间证明根退役。 */
    until = now() + .1;
    while (now() < until)
        production_gate_pump(&gate);
    check(!gate.replied, "owned active root retired before original return");
    production_release_vo(&gate);
    until = now() + 2;
    while (!gate.retired || !gate.replied) {
        prepare(now() < until, "owned original return or terminal missing after release");
        production_gate_pump(&gate);
    }
    check(gate.result.operation == owner && incarnation && gate.result.executed,
          "original B reply borrowed other owner or did not execute");
    if (interrupt) {
        check(gate.result.outcome != 0 && gate.result.settled &&
              (counter_active ? (gate.result.reason == 9 && !gate.result.terminal) :
               (gate.result.reason == 12 || gate.result.reason == 13)),
              "running B interruption was washed into success or wrong sticky cause");
    } else {
        production_success(gate.result);
    }
    causal_vo_armed = false;
    production_unique(player, gate.userdata);

    matrix_case(counter_active ? "ACTIVE_REVISION_EXHAUSTION_RETAINS_ROOT_AND_NONE_TERMINAL" :
                interrupt ? "RUNNING_B_SURVIVES_C_RESET_STICKY_FAILURE" :
                arm[1] == 'F' ? "OWNED_AF_NO_EARLY_SUCCESS" : "OWNED_AR_NO_EARLY_SUCCESS",
                "PASS", "real owned gate tuple; no early settlement; exact original return and unique original reply");
}

static void production_vo_roots(void)
{
    production_vo_case("AF", false, false);
    production_vo_case("AR", false, false);
    production_vo_case("AF", true, false);
    /* 旧公开 H 的真假仍由真实普通 seek 观察，不要求把 H 消灭。 */
    production_gate_drain();
    struct vo_trace warmup = causal_boundary(true);
    bool legacy_hint = causal_case(1, "AF", warmup);
    printf("LEGACY_HINT_STILL_POSSIBLE_OBSERVATION %d\n", legacy_hint);
    matrix_case("LEGACY_HINT_COMPATIBILITY_OBSERVATION", "PASS", "ordinary H observed separately; no production owner assigned to ordinary B or C");
}


struct core_trace {
    char phase;
    uint64_t operation, incarnation, revision, generation;
};

static bool production_core_trace(struct core_trace *entry, int milliseconds)
{
    struct pollfd descriptor = {core_fd, POLLIN, 0};
    int ready = poll(&descriptor, 1, milliseconds);
    prepare(ready >= 0, "core trace poll failed");
    if (!ready)
        return false;
    char packet[160] = {0}, values[4][24];
    ssize_t size = recv(core_fd, packet, sizeof(packet) - 1, MSG_TRUNC);
    prepare(size > 0 && size < (ssize_t)sizeof(packet), "core packet missing or truncated");
    int consumed = 0;
    prepare(sscanf(packet, "%c %23s %23s %23s %23s%n", &entry->phase, values[0], values[1],
            values[2], values[3], &consumed) == 5 && packet[consumed] == '\n' && !packet[consumed + 1],
            "malformed core tuple");
    entry->operation = trace_number(values[0]);
    entry->incarnation = trace_number(values[1]);
    entry->revision = trace_number(values[2]);
    entry->generation = trace_number(values[3]);
    printf("CORE_TRACE %s", packet);
    prepare(entry->phase != 'T', "real core seam timed out; preparation failure");
    return true;
}

static void production_core_drain(void)
{
    struct core_trace entry;
    int count = 0;
    while (production_core_trace(&entry, 0))
        prepare(++count < 256, "core trace drain capacity exceeded");
}

static int64_t production_recreate(const char *fixture, const char *counters, bool defer)
{
    /* 各受控起点只在新 MPContext 创建前生效，不修改已有实例计数。 */
    api_mpv_destroy(other);
    api_mpv_terminate_destroy(player);
    drain_trace();
    drain_vo_trace();
    production_core_drain();
    prepare(!live_vo_id, "old VO allocation survived real terminate");
    if (counters)
        prepare(setenv("NASPLAYER_SEEK_TEST_COUNTERS", counters, 1) == 0, "counter fixture env failed");
    else
        unsetenv("NASPLAYER_SEEK_TEST_COUNTERS");
    if (defer)
        prepare(setenv("NASPLAYER_SEEK_TEST_DEFER_OWNED", "1", 1) == 0, "defer fixture env failed");
    else
        unsetenv("NASPLAYER_SEEK_TEST_DEFER_OWNED");
    printf("COUNTER_FIXTURE seed=%s defer=%d\n", counters ? counters : "UNSET", defer);
    player = api_mpv_create();
    assert(player);
    const char *options[][2] = {{"config", "no"}, {"idle", "yes"}, {"pause", "yes"},
        {"vo", "null"}, {"ao", "null"}, {"terminal", "no"}, {"keep-open", "yes"},
        {"video-latency-hacks", "yes"}};
    for (size_t i = 0; i < sizeof(options) / sizeof(options[0]); i++)
        prepare(api_mpv_set_option_string(player, options[i][0], options[i][1]) >= 0,
                "recreated fixture option failed");
    prepare(api_mpv_initialize(player) >= 0, "recreated player initialization failed");
    other = api_mpv_create_client(player, "core-s1-independent-client");
    assert(other);
    prepare(api_mpv_request_event(player, MPV_EVENT_SEEK, 1) >= 0 &&
            api_mpv_request_event(player, MPV_EVENT_PLAYBACK_RESTART, 1) >= 0,
            "recreated event subscription failed");
    int64_t entry = load(fixture);
    /* 无 arm 的初始化有限根收齐，再发任何生产请求。 */
    causal_boundary(false);
    production_core_drain();
    return entry;
}

static void production_queued_superseded(const char *fixture)
{
    production_recreate(fixture, NULL, true);
    production_gate_drain();
    uint64_t userdata = production_submit(player, "2");
    struct core_trace queued = {0}, entry;
    double until = now() + 1.2;
    while (!queued.operation) {
        prepare(now() < until, "real deferred owned queue not observed");
        if (production_core_trace(&entry, 10) && entry.phase == 'q')
            queued = entry;
    }
    prepare(queued.operation && queued.generation, "deferred queue lacks original owner/load");
    /* C 的 AF 可在途；B 无物理根，必须独立结清，不能等 C 首帧。 */
    causal_vo_armed = true;
    causal_vo_released = false;
    prepare(send(vo_fd, "AF", 2, MSG_NOSIGNAL) == 2, "cannot arm ordinary C first frame");
    const char *args[] = {"seek", "2", "absolute+exact", NULL};
    command(other, args);
    struct vo_trace held = {0}, vo;
    bool replied = false;
    struct result result = {0};
    until = now() + 1.2;
    while (!held.vo_id || !replied) {
        prepare(now() < until, "B reply or ordinary C gate not reached");
        if (vo_trace_read(&vo, 0) && vo.phase == 'F' && (vo.flags & 256)) {
            check(!vo.owner && !vo.incarnation, "ordinary C inherited queued B identity");
            held = vo;
        }
        mpv_event *reply = event(player, .01);
        if (reply->event_id == MPV_EVENT_COMMAND_REPLY) {
            check(!replied && reply->reply_userdata == userdata && reply->error == 0 && reply->data,
                  "queued B reply wrong identity transport or duplicate");
            result = validate(&((mpv_event_command *)reply->data)->result, 2, false);
            check(result.outcome == 1 && result.reason == 12 && !result.executed && result.settled &&
                  result.operation == queued.operation && result.generation == queued.generation &&
                  result.landing == 3, "queued B borrowed ordinary C execution or landing");
            replied = true;
        }
    }
    check(replied && held.vo_id, "queued B waited for C instead of retiring own empty roots");
    causal_vo_released = true;
    prepare(send(vo_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release ordinary C");
    const char *order = "dVvKf";
    int next = 0;
    until = now() + 2;
    while (order[next]) {
        prepare(now() < until, "ordinary C original call failed to return");
        if (vo_trace_read(&vo, 10) && same_vo_tuple(vo, held) && strchr(order, vo.phase)) {
            check(vo.phase == order[next] && !vo.owner && !vo.incarnation,
                  "ordinary C original return order or owner changed");
            next++;
        }
    }
    causal_vo_armed = false;
    production_unique(player, userdata);
    struct result next_request = production_seek(other, "3", 3);
    production_success(next_request);
    check(next_request.operation == queued.operation + 1, "superseded B or ordinary C consumed extra operation identity");
    matrix_case("QUEUED_B_SUPERSEDED_NO_C_FRAME_BORROW", "PASS",
                "B original q and userdata SUPERSEDED_SETTLED executed false before ordinary C held first frame returned");
}

static void production_counters(const char *fixture)
{
    production_recreate(fixture, "9223372036854775807:9223372036854775807:0:0", false);
    struct result high = production_seek(player, "2", 2);
    production_success(high);
    check(high.operation == UINT64_C(9223372036854775808) &&
          high.accepted == UINT64_C(9223372036854775808), "uint64 identity lost above signed boundary");
    matrix_case("UINT64_CROSS_SIGNED_BOUNDARY", "PASS", "real canonical STRING operation and revision above INT64_MAX");
    production_recreate(fixture, "18446744073709551614:0:0:0", false);
    struct result maximum = production_seek(other, "2", 2);
    production_success(maximum);
    check(maximum.operation == UINT64_MAX, "UINT64_MAX was not issued exactly once");
    struct result exhausted = production_seek(player, "3", 3);
    check(exhausted.outcome == 5 && exhausted.reason == 8 && !exhausted.operation,
          "operation counter wrapped or failed to refuse next admission");
    const char *ordinary[] = {"seek", "3", "absolute+exact", NULL};
    command(other, ordinary);
    wait_position(3);
    matrix_case("OPERATION_MAX_ONCE_AND_ORDINARY_SURVIVES", "PASS", "MAX issued once next refused with NONE; ordinary seek still works");
    production_recreate(fixture, "0:18446744073709551614:0:0", false);
    maximum = production_seek(player, "2", 2);
    production_success(maximum);
    check(maximum.accepted == UINT64_MAX && maximum.terminal == UINT64_MAX,
          "revision MAX was truncated or double-incremented on execution");
    exhausted = production_seek(other, "3", 3);
    check(exhausted.outcome == 5 && exhausted.reason == 9, "revision exhaustion did not fail closed");
    command(other, ordinary);
    wait_position(3);
    matrix_case("REVISION_MAX_ONCE_AND_ORDINARY_SURVIVES", "PASS", "real accepted terminal MAX then stable exhaustion refusal");
    production_recreate(fixture, "0:0:9223372036854775806:0", false);
    maximum = production_seek(player, "2", 2);
    production_success(maximum);
    check(maximum.generation == INT64_MAX, "load generation signed maximum not preserved");
    load(fixture);
    wait_position(0);
    exhausted = production_seek(other, "2", 2);
    check(exhausted.outcome == 5 && exhausted.reason == 10 && !exhausted.generation,
          "generation 2^63 was admitted or old load identity borrowed");
    command(other, ordinary);
    wait_position(3);
    matrix_case("GENERATION_LIMIT_RELOAD_ORDINARY_SURVIVES", "PASS", "same URI next real START_FILE refuses generation 2^63 while ordinary playback remains");
    production_recreate(fixture, "0:0:0:18446744073709551615", false);
    exhausted = production_seek(player, "2", 2);
    check(exhausted.outcome == 5 && exhausted.reason == 11, "internal incarnation exhaustion not fail closed");
    matrix_case("INTERNAL_ID_EXHAUSTION", "PASS", "test-only starting point drives real admission failure without wrap");
    production_recreate(fixture, "0:18446744073709551614:0:0", false);
    counter_active = true;
    production_vo_case("AF", true, false);
    counter_active = false;
}


static void production_core_arm(char phase)
{
    production_core_drain();
    char command[] = {'A', phase};
    core_armed = true;
    core_released = false;
    prepare(send(core_fd, command, 2, MSG_NOSIGNAL) == 2, "cannot arm original core phase");
}

static struct core_trace production_core_wait(char phase)
{
    struct core_trace entry;
    double until = now() + 1.2;
    for (;;) {
        prepare(now() < until, "original core phase not reached");
        if (production_core_trace(&entry, 10) && entry.phase == phase)
            return entry;
    }
}

static void production_core_release(void)
{
    prepare(core_armed && !core_released, "duplicate core release");
    core_released = true;
    prepare(send(core_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release core phase once");
    core_armed = false;
}

static void production_abort_handshake(const char *fixture, char phase, bool no_load)
{
    int64_t entry = production_recreate(fixture, NULL, false);
    if (no_load) {
        const char *stop[] = {"stop", NULL};
        command(player, stop);
        wait_stop_end(entry);
    }
    production_gate_drain();
    production_core_arm(phase);
    uint64_t userdata = production_submit(player, "2");
    struct core_trace registered = production_core_wait(phase);
    api_mpv_abort_async_command(player, userdata);
    production_core_release();
    struct result result = production_reply(player, userdata, 2);
    check((result.outcome == 5 || result.outcome == 3) && result.reason == 7 &&
          !result.executed && result.settled, "registered abort was lost before or after callback installation");
    if (no_load)
        check(result.outcome == 5 && !result.operation && !result.generation &&
              !result.accepted && !result.terminal && !result.actual_present && result.landing == 3,
              "explicit no-load cancellation borrowed identity or acquired owned work");
    production_unique(player, userdata);
    struct core_trace after;
    while (production_core_trace(&after, 0))
        check(after.phase != 'q', "cancelled pre-admission request created owned queue");
    if (no_load) {
        char trace_phase; double pts; int flags;
        while (trace(&trace_phase, &pts, &flags, 0))
            check(trace_phase != 'Q' && trace_phase != 'P' && trace_phase != 'D',
                  "explicit no-load cancellation queued ordinary seek or demux work");
        struct result refused = production_seek(other, "3", 3);
        check(refused.outcome == 5 && refused.reason == 3,
              "other client lost no-load refusal after explicit cancellation");
        load(fixture);
    }
    production_success(production_seek(other, "3", 3));
    printf("HANDSHAKE_ORIGINAL phase=%c operation=%"PRIu64" generation=%"PRIu64"\n",
           phase, registered.operation, registered.generation);
    matrix_case(no_load ? (phase == 'R' ? "NO_LOAD_ABORT_REGISTERED_BEFORE_CALLBACK" : "NO_LOAD_ABORT_AFTER_CALLBACK_BEFORE_HANDSHAKE") :
                phase == 'R' ? "ABORT_REGISTERED_BEFORE_CALLBACK_RETRIGGER" : "ABORT_AFTER_CALLBACK_BEFORE_HANDSHAKE",
                "PASS", "real API abort at original registered phase; no executed root; reservation completes once and next request succeeds");
}

struct destroy_job {
    mpv_handle *client;
    atomic_bool entered, returned;
};

static void *production_destroy_thread(void *argument)
{
    struct destroy_job *job = argument;
    atomic_store(&job->entered, true);
    api_mpv_destroy(job->client);
    atomic_store(&job->returned, true);
    return NULL;
}

static void production_nonlast_destroy(const char *arm)
{
    struct result baseline = production_seek(player, "2", 2);
    lifecycle_baseline(baseline);
    production_gate_drain();
    mpv_handle *victim = api_mpv_create_client(player, "core-s1-destroy-victim");
    assert(victim);
    struct production_gate gate = {.target = 3, .arm = arm};
    struct lifecycle_barrier barrier = {0};
    lifecycle_arm(&barrier, &gate, victim, arm);
    prepare(barrier.held.owner == baseline.operation + 1,
            "PREPARATION_NOT_READY nonlast held owner not next baseline operation");
    lifecycle_action(&barrier);
    struct destroy_job job = {.client = victim};
    atomic_init(&job.entered, false);
    atomic_init(&job.returned, false);
    pthread_t thread;
    prepare(pthread_create(&thread, NULL, production_destroy_thread, &job) == 0,
            "cannot start real nonlast destroy caller");
    double until = now() + .5;
    while (!atomic_load(&job.returned)) {
        prepare(now() < until && now() < barrier.hard_deadline,
                "nonlast destroy waited on held driver instead of releasing reservation");
        lifecycle_read(&barrier, NULL);
        for (int i = barrier.action_index; i < barrier.count; i++)
            check(!lifecycle_tuple(barrier.entries[i], barrier.held) ||
                  !strchr("dVvKfr", barrier.entries[i].phase), "nonlast original root returned before release");
    }
    prepare(pthread_join(thread, NULL) == 0, "nonlast destroy caller was not joined after return");
    /* victim 已释放；不再读取它的事件或指针。 */
    lifecycle_release(&barrier);
    until = now() + 2;
    while (!lifecycle_complete(&barrier)) {
        prepare(now() < until, "PREPARATION_NOT_READY complete orphan original frame trace unavailable");
        lifecycle_read(&barrier, NULL);
    }
    causal_vo_armed = false;
    lifecycle_recover(baseline, barrier.held, baseline.accepted + 2);
    printf("DESTROY_ORIGINAL userdata=%"PRIu64" owner=%"PRIu64" returned_before_release=1\n",
           gate.userdata, barrier.held.owner);
    matrix_case(arm[1] == 'F' ? "NONLAST_DESTROY_RUNNING_FRAME" : "NONLAST_DESTROY_RUNNING_RESET", "PASS",
                "original Q and held gate before nonlast destroy; complete original trace; bounded public admission recovery");
}

static void production_destroy_before_handshake(const char *fixture, bool no_load)
{
    int64_t load_entry = production_recreate(fixture, NULL, false);
    if (no_load) {
        const char *stop[] = {"stop", NULL};
        command(player, stop);
        wait_stop_end(load_entry);
    }
    production_gate_drain();
    mpv_handle *victim = api_mpv_create_client(player, "core-s1-destroy-before-handshake");
    assert(victim);
    production_core_arm('H');
    uint64_t userdata = production_submit(victim, "2");
    production_core_wait('H');
    struct destroy_job job = {.client = victim};
    atomic_init(&job.entered, false);
    atomic_init(&job.returned, false);
    pthread_t thread;
    prepare(pthread_create(&thread, NULL, production_destroy_thread, &job) == 0,
            "cannot start destroy before handshake");
    bool destroying = false, scanned = false;
    double until = now() + .5;
    struct core_trace entry;
    while (!scanned) {
        prepare(now() < until, "actual destroying or abort scan not observed before handshake release");
        if (!production_core_trace(&entry, 10))
            continue;
        if (entry.phase == 'd') {
            check(!destroying && !entry.operation && !entry.incarnation && !entry.revision && !entry.generation,
                  "client destroying observation has foreign core identity");
            destroying = true;
        }
        if (entry.phase == 's') {
            check(destroying && !scanned && !entry.operation && !entry.incarnation && !entry.revision && !entry.generation,
                  "abort scan return lacks original destroying order");
            scanned = true;
        }
    }
    check(!atomic_load(&job.returned), "destroy returned before original pending reply reservation retired");
    production_core_release();
    until = now() + 1.2;
    while (!atomic_load(&job.returned)) {
        prepare(now() < until, "destroy after closing handshake did not return");
        if (production_core_trace(&entry, 10))
            check(entry.phase != 'q' && !entry.operation,
                  "destroy-before-handshake request acquired an owned operation");
    }
    prepare(pthread_join(thread, NULL) == 0, "destroy-before-handshake caller not joined");
    char phase; double pts; int flags;
    while (trace(&phase, &pts, &flags, 0))
        check(phase != 'Q' && phase != 'P' && phase != 'D',
              "destroy-before-handshake request created ordinary queue or demux side effect");
    if (no_load) {
        struct result refused = production_seek(other, "3", 3);
        check(refused.outcome == 5 && refused.reason == 3,
              "other client lost no-load refusal after nonlast closing");
        load(fixture);
    }
    production_success(production_seek(other, "3", 3));
    printf("DESTROY_HANDSHAKE userdata=%"PRIu64" destroying_then_scan_before_H_release=1 zero_owned_effect=1\n", userdata);
    matrix_case(no_load ? "NO_LOAD_NONLAST_CLOSING_ZERO_SIDE_EFFECT" : "D03_DESTROY_BEFORE_HANDSHAKE_ZERO_SIDE_EFFECT", "PASS",
                "real d then s while original pre-H gate held; destroy returns after release; no operation queue demux side effect and other client succeeds");
}


static void production_unload_hook(const char *fixture)
{
    mpv_handle *hook_client = api_mpv_create_client(player, "core-s1-unload-hook");
    assert(hook_client);
    uint64_t hook_userdata = ++production_userdata;
    prepare(api_mpv_hook_add(hook_client, hook_userdata, "on_unload", 0) >= 0,
            "cannot add real unload hook");
    const char *reload[] = {"loadfile", fixture, "replace", NULL};
    command(player, reload);
    uint64_t hook_id = 0;
    double until = now() + 8;
    while (!hook_id) {
        prepare(now() < until, "real unload hook not reached");
        mpv_event *reply = event(hook_client, .01);
        if (reply->event_id != MPV_EVENT_HOOK)
            continue;
        prepare(reply->reply_userdata == hook_userdata && reply->data, "hook has wrong original userdata");
        mpv_event_hook *hook = reply->data;
        prepare(hook->name && !strcmp(hook->name, "on_unload"), "wrong actual unload hook");
        hook_id = hook->id;
    }
    struct result refused = production_seek(player, "2", 2);
    check(refused.outcome == 5 && refused.reason == 5 && !refused.operation && !refused.executed && refused.settled,
          "unload hook accepted owned work or borrowed old identity");
    prepare(api_mpv_hook_continue(hook_client, hook_id) >= 0, "real unload hook did not continue");
    bool loaded = false;
    until = now() + 8;
    while (!loaded) {
        prepare(now() < until, "load did not resume after original unload hook");
        loaded = event(player, .01)->event_id == MPV_EVENT_FILE_LOADED;
    }
    api_mpv_destroy(hook_client);
    production_success(production_seek(other, "2", 2));
    matrix_case("TAIL_UNLOAD_HOOK_ADMISSION_CLOSE", "PASS",
                "real on_unload hook closes owned admission; explicit hook continue permits subsequent new-load owned success");
}

static uint64_t production_list_accepted_owners(int expected, uint64_t previous_operation,
                                                uint64_t original_generation)
{
    /* C 只观察原摘 active/清 ctx 后的真完成点，不用尾部普通 seek 代子命令接纳。 */
    struct core_trace entry;
    int count = 0;
    uint64_t last = previous_operation;
    while (production_core_trace(&entry, 0)) {
        if (entry.phase != 'C')
            continue;
        check(count < expected && entry.operation && entry.operation == last + 1 &&
              entry.generation == original_generation && entry.revision,
              "command-list owned child was BUSY NOT_STARTED or lacked its own accepted identity");
        last = entry.operation;
        count++;
    }
    check(count == expected, "command-list lacks each expected owned child completion identity");
    printf("CONTINUATION_ACCEPTED count=%d first=%"PRIu64" last=%"PRIu64" generation=%"PRIu64"\n",
           count, previous_operation + 1, last, original_generation);
    return last;
}

static void production_completion_reentry(const char *fixture)
{
    production_recreate(fixture, NULL, false);
    struct result origin = production_seek(player, "2", 2);
    production_success(origin);
    production_core_drain();
    const char *sequence = "nasplayer-seek-settled-v1 2; nasplayer-seek-settled-v1 3; seek 4 absolute+exact";
    prepare(api_mpv_command_string(player, sequence) >= 0, "real command-list completion continuation failed");
    uint64_t seek_child = production_list_accepted_owners(2, origin.operation, origin.generation);
    wait_position(4);
    struct result after_seek = production_seek(other, "2", 2);
    production_success(after_seek);
    check(after_seek.operation == seek_child + 1 && after_seek.generation == origin.generation,
          "synchronous owned continuation did not independently consume exactly two accepted identities");
    matrix_case("CMD_LIST_REENTER_SEEK", "PASS", "two distinct accepted original C identities then ordinary seek and next contiguous owned identity");
    char reload[PATH_MAX + 160];
    prepare(!strchr(fixture, '\'') && !strchr(fixture, ';'), "fixture path not safe for fixed command-list");
    snprintf(reload, sizeof(reload), "nasplayer-seek-settled-v1 2; loadfile '%s' replace", fixture);
    struct result before = production_seek(player, "2", 2);
    production_success(before);
    production_core_drain();
    prepare(api_mpv_command_string(player, reload) >= 0, "completion continuation reload failed");
    uint64_t load_child = production_list_accepted_owners(1, before.operation, before.generation);
    double until = now() + 8;
    bool loaded = false, started = false;
    int64_t continuation_entry = -1;
    unsigned diagnostics = 0, omitted = 0;
    while (!loaded) {
        prepare(now() < until, "continuation real load did not reach FILE_LOADED");
        mpv_event *reply = event(player, .01);
        int kind = reply->event_id;
        if (kind != MPV_EVENT_START_FILE && kind != MPV_EVENT_END_FILE &&
            kind != MPV_EVENT_FILE_LOADED)
            continue;
        int64_t observed = -1;
        int reason = -1, error = 0;
        if (kind == MPV_EVENT_START_FILE) {
            mpv_event_start_file *data = reply->data;
            prepare(data && !started, "missing or duplicate continuation START_FILE");
            continuation_entry = observed = data->playlist_entry_id;
            started = true;
        } else if (kind == MPV_EVENT_END_FILE) {
            mpv_event_end_file *data = reply->data;
            prepare(data, "missing continuation END_FILE payload");
            observed = data->playlist_entry_id;
            reason = data->reason;
            error = data->error;
        }
        if (diagnostics++ < 16)
            printf("CONTINUATION_LOAD_EVENT event=%d entry=%" PRId64
                   " observed=%" PRId64 " reason=%d error=%d\n",
                   kind, continuation_entry, observed, reason, error);
        else
            omitted++;
        prepare(kind != MPV_EVENT_END_FILE || !started || observed != continuation_entry,
                "current continuation load ended before FILE_LOADED");
        if (kind == MPV_EVENT_FILE_LOADED) {
            prepare(started, "continuation FILE_LOADED lacks current START_FILE");
            loaded = true;
            printf("CONTINUATION_LOAD_READY entry=%" PRId64 " omitted=%u\n",
                   continuation_entry, omitted);
            fflush(stdout);
        }
    }
    struct result after = production_seek(other, "2", 2);
    production_success(after);
    check(after.generation > before.generation && after.operation == load_child + 1,
          "completion reentry reload reused old identity or skipped the owned child");
    matrix_case("CMD_LIST_REENTER_LOAD", "PASS", "original owned child C has independent accepted identity before continuation load and next generation request");
    production_core_drain();
    prepare(api_mpv_command_string(player, "nasplayer-seek-settled-v1 2; stop") >= 0,
            "completion continuation stop failed");
    uint64_t stop_child = production_list_accepted_owners(1, after.operation, after.generation);
    wait_stop_end(continuation_entry);
    struct result stopped = production_seek(other, "2", 2);
    check(stopped.outcome == 5 && stopped.reason == 3, "continuation stop retained old active admission");
    matrix_case("CMD_LIST_REENTER_STOP", "PASS", "accepted original owned child C precedes real stop and no-load refusal without residual reservation");
    load(fixture);
    struct result resumed = production_seek(player, "2", 2);
    production_success(resumed);
    check(resumed.operation == stop_child + 1 && resumed.generation > after.generation,
          "stop continuation child was not independently accepted or refusal consumed identity");
}

static void production_demux_case(bool abort_request)
{
    production_success(production_seek(player, "2", 2));
    production_gate_drain();
    struct production_gate gate = {.target = 3};
    causal_demux_armed = true;
    causal_demux_released = false;
    prepare(send(gate_fd, "A", 1, MSG_NOSIGNAL) == 1, "cannot arm real owned demux callback");
    gate.userdata = production_submit(player, "3");
    double until = now() + 2;
    while (!gate.demux_held) {
        prepare(now() < until, "owned real demux callback not reached");
        production_gate_pump(&gate);
        check(!gate.replied, "owned completion preceded real demux callback entry");
    }
    struct result busy = production_seek(other, "2", 2);
    check(busy.outcome == 6 && busy.reason == 1 && !busy.operation && !busy.accepted &&
          !busy.generation && !busy.executed && busy.settled,
          "second active request did not refuse without borrowing B identity");
    if (abort_request)
        api_mpv_abort_async_command(player, gate.userdata);
    until = now() + .1;
    while (now() < until)
        production_gate_pump(&gate);
    if (abort_request)
        check(gate.replied && gate.result.outcome == 7 && !gate.result.settled,
              "demux abort returned fake settlement while original callback still held");
    else
        check(!gate.replied, "demux running root did not block success");
    causal_demux_released = true;
    gate.released = true;
    prepare(send(gate_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release original demux callback once");
    until = now() + 2;
    while (!gate.demux_returned || !gate.replied) {
        prepare(now() < until, "real demux return or original owned terminal missing");
        production_gate_pump(&gate);
    }
    causal_demux_armed = false;
    if (!abort_request)
        production_success(gate.result);
    production_unique(player, gate.userdata);
    struct result recovered = production_seek(other, "2", 2);
    production_success(recovered);
    check(recovered.operation == gate.result.operation + 1,
          "BUSY rejection consumed identity or orphan root contaminated next request");
    production_unique(player, gate.userdata);
    matrix_case(abort_request ? "DEMUX_RUNNING_ABORT_TOMBSTONE_RETIREMENT" : "DEMUX_RUNNING_NO_EARLY_SUCCESS_AND_BUSY", "PASS",
                "real original demux callback D R E; active BUSY has no foreign id; original userdata completes once; subsequent request succeeds");
}


static void production_real_demux_sequences(const char *fixture, const char *audio_fixture)
{
    const char *backward[] = {"set", "play-direction", "backward", NULL};
    command(player, backward);
    load(fixture);
    production_success(production_seek(player, "3", 3));
    production_success(production_seek(other, "2", 2));
    matrix_case("REAL_BACKWARD_TWO_OWNED_SEEKS", "PASS",
                "real public backward direction and two owned seeks; seed versus subsequent-window root provenance still separately required");
    const char *forward[] = {"set", "play-direction", "forward", NULL};
    command(player, forward);
    const char *cache[] = {"set", "demuxer-seekable-cache", "yes", NULL};
    command(player, cache);
    load(fixture);
    production_success(production_seek(player, "2", 2));
    production_success(production_seek(other, "3", 3));
    production_success(production_seek(player, "2", 2));
    matrix_case("REAL_CACHE_ENABLED_TWO_DIRECTION_SEEK_SEQUENCE", "PASS",
                "owned local media with actual seekable packet cache enabled; cache-hit resume root timing requires its real provenance trace");
    const char *external[] = {"audio-add", audio_fixture, "select", NULL};
    command(player, external);
    production_success(production_seek(player, "2", 2));
    production_success(production_seek(other, "3", 3));
    matrix_case("REAL_SELECTED_EXTERNAL_AUDIO_DEMUX_SUCCESS", "PASS",
                "actual external WAV selected through original public audio-add; two owned requests across selected demuxes");
}

static void production_unreachable_ledger(const char *group)
{
    /* 这些生产路径必须保留约束证明或另有真实可达夹具，不能伪造 trace 充 runtime。 */
    static const char *vo[] = {
        "VO_A_QUEUED_BEFORE_RENDER_AND_DISCARD", "VO_C_OVERLAPPING_OLD_NEW_INCARNATION",
        "VO_D_RESET_BATCH_BEFORE_AFTER_FLAG_TAKE", "VO_E_STALE_WAKEUP_WRONG_GENERATION",
        "VO_F_HARDWARE_GPU_REAL_DISPLAY", "VO_G_HACKS_FALSE_ORIGINAL_SYNC_WAIT_BOUNDARY"};
    static const char *demux[] = {
        "D01_CACHE_HIT_RESTART_WITH_CACHE_RESUME_QUEUED", "D01_FLUSH_QUEUED_KEEP_RUNNING",
        "D01_SAME_OWNER_OLD_INCARNATION_RUNNING", "D01_SELECTED_EXTERNAL_DEMUX_PARTIAL_FAILURE",
        "D01_INITIAL_BACKWARD_SEED_RECHECK_RESUME", "D01_ORDINARY_BACKWARD_NEXT_WINDOW_UNOWNED",
        "D01_RANGE_JOIN_TRACK_REFRESH_UNOWNED", "D01_NORMAL_CACHE_MAINTENANCE_FINITE"};
    static const char *lifecycle[] = {
        "D03_DESTROYED_CLIENT_RESULT_SCHEMA_RESERVATION_PROOF",
        "NO_LOAD_CLIENT_DESTROYING_RESULT_SCHEMA",
        "D03_RESERVED_REPLY_ABORT_LIST_ASAN_UAF", "LAST_STRONG_HANDLE_SHUTDOWN_INFLIGHT"};
    static const char *tail[] = {
        "TAIL_REFRESH_QUEUED_CURRENT_RESTART_THREE_BRANCHES", "TAIL_AO_UPDATE_PTS_RESET_FILTER_RECONFIG_FAILURE",
        "TAIL_DEMUX_DECODE_OUTPUT_FAIL_STICKY",
        "TAIL_SEAL_STALE_VO_SNAPSHOT_ATOMICITY"};
    const char **items = NULL;
    size_t size = 0;
    if (!strcmp(group, "vo-roots")) {
        items = vo; size = sizeof(vo) / sizeof(vo[0]);
    } else if (!strcmp(group, "demux-cache")) {
        items = demux; size = sizeof(demux) / sizeof(demux[0]);
    } else if (!strcmp(group, "lifecycle")) {
        items = lifecycle; size = sizeof(lifecycle) / sizeof(lifecycle[0]);
    } else if (!strcmp(group, "tail-reentry")) {
        items = tail; size = sizeof(tail) / sizeof(tail[0]);
    }
    for (size_t i = 0; i < size; i++)
        matrix_case(items[i], "CONSTRAINT_PROOF_REQUIRED",
                    "not runtime-proven by current local finite Y4M WAV fixture and existing real gate seam; no fake event or success accepted");
    if (!strcmp(group, "counters")) {
        matrix_case("PRIVATE_VO_FRAME_RESET_ID_EXHAUSTION", "CONSTRAINT_PROOF_REQUIRED",
                    "current test-only counter seam controls incarnation only; private VO serial and frame counters require separate real boundary reachability");
    }
    if (!strcmp(group, "wire-positive")) {
        matrix_case("WIRE_NAN_INFINITY_TYPED_INPUT_AND_MP_NOPTS_ACTUAL", "NOT_RUN",
                    "nonfinite parser or actual MP_NOPTS fault path requires real typed command and known original failure source; no substituted payload");
        matrix_case("REPLY_BEFORE_SUBMIT_RETURN", "NOT_RUN",
                    "not forced by current scheduling; original userdata allocated before submit; no claim from ordinary fast completion");
    }
}


static void production_nonfinite_inputs(void)
{
    const double values[] = {NAN, INFINITY, -INFINITY};
    const char *ids[] = {"TYPED_NAN", "TYPED_POSITIVE_INFINITY", "TYPED_NEGATIVE_INFINITY"};
    for (int i = 0; i < 3; i++) {
        mpv_node values_node[] = {
            {.format = MPV_FORMAT_STRING, .u.string = "nasplayer-seek-settled-v1"},
            {.format = MPV_FORMAT_DOUBLE, .u.double_ = values[i]}};
        mpv_node_list arguments = {.num = 2, .values = values_node};
        mpv_node command_node = {.format = MPV_FORMAT_NODE_ARRAY, .u.list = &arguments};
        uint64_t userdata = ++production_userdata;
        int submitted = api_mpv_command_node_async(player, userdata, &command_node);
        printf("TYPED_INVALID_INPUT id=%s submit=%d userdata=%"PRIu64"\n", ids[i], submitted, userdata);
        if (submitted < 0) {
            /* 原 parser 在入 core 前拒绝不证明结构化终态，但也不能假报功能失败。 */
            matrix_case(ids[i], "NOT_RUN", "original public typed parser refused before core admission; structured invalid-target result not exercised");
            continue;
        }
        struct result value = production_reply(player, userdata, NAN);
        check(value.outcome == 5 && value.reason == 2 && !value.requested_present &&
              !value.actual_present && !value.executed && value.settled,
              "nonfinite typed target escaped as accepted or malformed payload");
        production_unique(player, userdata);
        matrix_case(ids[i], "PASS", "real typed nonfinite target returns NONE seconds and original structured invalid-target refusal");
    }
}

static void production_detach_before_complete(const char *fixture)
{
    production_recreate(fixture, NULL, false);
    production_core_arm('C');
    uint64_t first_userdata = production_submit(player, "2");
    struct core_trace completed = production_core_wait('C');
    check(completed.operation && completed.generation, "pre-complete core trace lacks immutable old identity");
    uint64_t second_userdata = production_submit(other, "3");
    production_core_release();
    struct result first = production_reply(player, first_userdata, 2);
    struct result second = production_reply(other, second_userdata, 3);
    production_success(first);
    production_success(second);
    check(first.operation == completed.operation && first.generation == completed.generation &&
          second.operation > first.operation && second.generation == first.generation,
          "completion path reused old identity or left old active reservation");
    production_unique(player, first_userdata);
    production_unique(other, second_userdata);
    matrix_case("SEALED_DETACHED_BEFORE_COMPLETE_NEXT_REQUEST", "PASS",
                "real original C gate after detach before complete; next queued async request owns new id and old reply remains immutable");
}


static void production_abort_before_registration(const char *fixture)
{
    production_recreate(fixture, NULL, false);
    production_core_arm('C');
    uint64_t first_userdata = production_submit(player, "2");
    struct core_trace first_completed = production_core_wait('C');
    uint64_t second_userdata = production_submit(other, "3");
    /* 原 core 仍在前一条完成点，第二条只进 dispatch，尚未注册 abort。 */
    api_mpv_abort_async_command(other, second_userdata);
    production_core_release();
    struct result first = production_reply(player, first_userdata, 2);
    struct result second = production_reply(other, second_userdata, 3);
    production_success(first);
    production_success(second);
    check(first.operation == first_completed.operation && second.operation == first.operation + 1 &&
          second.generation == first.generation, "abort before registration altered original no-effect ordering");
    production_unique(player, first_userdata);
    production_unique(other, second_userdata);
    matrix_case("D03_ABORT_BEFORE_REGISTRATION_ORIGINAL_NO_EFFECT", "PASS",
                "second async dispatch queued while first original C held; abort called before second registration; both real requests independently succeed once");
}

static void production_active_load_exhaustion(const char *fixture)
{
    production_recreate(fixture, "0:0:9223372036854775806:0", false);
    production_gate_drain();
    struct production_gate gate = {.target = 3, .arm = "AF", .allow_load_boundary = true};
    causal_vo_armed = true;
    causal_vo_released = false;
    prepare(send(vo_fd, "AF", 2, MSG_NOSIGNAL) == 2, "cannot arm old-generation first frame");
    gate.userdata = production_submit(player, "3");
    double until = now() + 1.2;
    while (!gate.vo_held) {
        prepare(now() < until, "old-generation owned first frame not held");
        production_gate_pump(&gate);
        check(!gate.replied, "old-generation operation completed before real first-frame gate");
    }
    gate.control_userdata = ++production_userdata;
    const char *reload[] = {"loadfile", fixture, "replace", NULL};
    prepare(api_mpv_command_async(other, gate.control_userdata, reload) >= 0, "real replacement load submit failed");
    until = now() + .5;
    while (!gate.control_replied) {
        prepare(now() < until, "replacement load command was not dispatched while old root held");
        production_gate_pump(&gate);
    }
    if (gate.replied)
        check(gate.result.outcome != 0 && !gate.result.settled && gate.result.generation == INT64_MAX,
              "old accepted operation borrowed exhausted next load or retired held root");
    production_release_vo(&gate);
    until = now() + 2;
    while (!gate.retired || !gate.replied) {
        prepare(now() < until, "old generation original return or failure result missing");
        production_gate_pump(&gate);
    }
    causal_vo_armed = false;
    check(gate.result.operation == gate.held.owner && gate.result.executed &&
          gate.result.generation == INT64_MAX && gate.result.outcome != 0 &&
          (gate.result.reason == 19 || gate.result.reason == 10),
          "accepted old-generation request lost identity or sticky replacement/exhaustion failure");
    until = now() + 8;
    while (!gate.loaded) {
        prepare(now() < until, "ordinary next START_FILE did not complete after old root returned");
        production_gate_pump(&gate);
    }
    production_unique(player, gate.userdata);
    struct result refused = production_seek(other, "2", 2);
    check(refused.outcome == 5 && refused.reason == 10 && !refused.operation && !refused.generation,
          "next real load wrapped generation or inherited prior active identity");
    const char *ordinary[] = {"seek", "2", "absolute+exact", NULL};
    command(other, ordinary);
    wait_position(2);
    matrix_case("ACTIVE_LOAD_EXHAUSTION_RETAINS_OLD_ROOT", "PASS",
                "accepted MAX-generation B survives real load replacement with original held root and identity; original root returns and new START_FILE refuses 2^63; ordinary seek still works");
}

static void production_empty_eof(const char *fixture)
{
    char empty[PATH_MAX];
    int length = snprintf(empty, sizeof(empty), "%s.empty.y4m", fixture);
    prepare(length > 0 && (size_t)length < sizeof(empty), "empty fixture path overflow");
    production_gate_drain();
    const char *args[] = {"loadfile", empty, "replace", NULL};
    command(player, args);
    bool started = false, loaded = false, ended = false;
    int64_t empty_entry = 0;
    int end_reason = -1, end_error = 0;
    double until = now() + 8;
    while (!loaded && !ended) {
        prepare(now() < until, "empty media did not reach its own real load or end boundary");
        mpv_event *reply = event(player, .01);
        if (reply->event_id == MPV_EVENT_START_FILE) {
            prepare(!started && reply->data, "missing or repeated empty-media START_FILE payload");
            /* 原队列已排尽且只发本次 replace；复制本次原 playlist id 后再收后续事件。 */
            empty_entry = ((mpv_event_start_file *)reply->data)->playlist_entry_id;
            started = true;
            printf("EMPTY_EOF_START entry=%"PRId64"\n", empty_entry);
        } else if (reply->event_id == MPV_EVENT_FILE_LOADED) {
            prepare(started, "empty media FILE_LOADED lacks this replacement START_FILE");
            loaded = true;
            printf("EMPTY_EOF_LOADED entry=%"PRId64"\n", empty_entry);
        } else if (reply->event_id == MPV_EVENT_END_FILE) {
            prepare(reply->data, "missing actual END_FILE payload");
            mpv_event_end_file *end = reply->data;
            /* 被替换旧文件的 END 不属于这次空媒体，不能据它宣称不可达。 */
            if (!started || end->playlist_entry_id != empty_entry) {
                printf("EMPTY_EOF_IGNORE_OTHER_END entry=%"PRId64" reason=%d error=%d\n",
                       end->playlist_entry_id, end->reason, end->error);
                continue;
            }
            end_reason = end->reason;
            end_error = end->error;
            ended = true;
            printf("EMPTY_EOF_END entry=%"PRId64" reason=%d error=%d\n",
                   empty_entry, end_reason, end_error);
        }
    }
    if (!loaded) {
        check(started && ended && (end_reason == MPV_END_FILE_REASON_EOF ||
              end_reason == MPV_END_FILE_REASON_ERROR),
              "empty-media probe ended through unrelated stop quit or redirect control");
        matrix_case("TAIL_EOF_WITHOUT_FRAME_FAILURE", "NOT_RUN",
                    "this empty-media START_FILE matched its own EOF or load-error END before FILE_LOADED; owned no-frame seek domain not reached");
    } else {
        struct result result = production_seek(player, "0", 0);
        if (!result.operation) {
            check(result.outcome == 5 && !result.executed && result.settled &&
                  (result.reason == 3 || result.reason == 4 || result.reason == 5),
                  "empty EOF NOT_RUN cannot hide BUSY or unrelated admission refusal");
            printf("EMPTY_EOF_REFUSAL entry=%"PRId64" outcome=%s reason=%s\n",
                   empty_entry, outcomes[result.outcome], reasons[result.reason]);
            matrix_case("TAIL_EOF_WITHOUT_FRAME_FAILURE", "NOT_RUN",
                        "this zero-frame load reached FILE_LOADED but original no-load no-seek-domain or admission-close transition refused before any owned operation");
        } else {
            check(result.outcome == 4 && result.reason == 20 && result.settled &&
                  !result.actual_present && result.landing == 2 &&
                  result.terminal && result.terminal >= result.accepted,
                  "admitted no-frame EOF requires FAILED_SETTLED PLAYBACK_ENDED and original terminal revision");
            matrix_case("TAIL_EOF_WITHOUT_FRAME_FAILURE", "PASS",
                        "this empty-media load admitted original request and uniquely returned FAILED_SETTLED PLAYBACK_ENDED EOF_WITHOUT_FRAME with NONE actual and valid terminal revision");
        }
    }
    load(fixture);
    production_success(production_seek(player, "2", 2));
}

static void production_wire_positive(const char *fixture, const char *short_fixture, const char *audio_fixture)
{
    production_nonfinite_inputs();
    struct result previous = {0};
    const char *targets[] = {"2", "2", "3.2"};
    const double seconds[] = {2, 2, 3.2};
    const char *ids[][2] = {{"POINT_FIRST", "POINT_SECOND"}, {"SAME_POINT_FIRST", "SAME_POINT_SECOND"},
                          {"POINT_3_2_FIRST", "POINT_3_2_SECOND"}};
    for (int hacks = 0; hacks < 2; hacks++) {
        const char *setting[] = {"set", "video-latency-hacks", hacks ? "yes" : "no", NULL};
        command(player, setting);
        for (int kind = 0; kind < 3; kind++) {
            for (int repeat = 0; repeat < 2; repeat++) {
                struct result value = production_seek(repeat ? other : player, targets[kind], seconds[kind]);
                production_success(value);
                if (previous.operation)
                    check(value.operation > previous.operation && value.generation == previous.generation,
                          "same-core identity was reused or load changed");
                previous = value;
                char id[96];
                snprintf(id, sizeof(id), "%s_HACKS_%d", ids[kind][repeat], hacks);
                matrix_case(id, "PASS", "real node reply and two-client core identity; unique bounded reply");
            }
        }
    }
    struct result invalid = production_seek(other, "-1", -1);
    check(invalid.outcome == 5 && invalid.reason == 2 && !invalid.operation && !invalid.executed && invalid.settled,
          "negative target must be structured NOT_STARTED INVALID_TARGET");
    struct result after = production_seek(player, "2", 2);
    production_success(after);
    check(after.operation == previous.operation + 1, "rejected target consumed operation id");
    matrix_case("INVALID_REJECTION_NO_ID_CONSUMPTION", "PASS", "negative request returned NONE identities; next accepted id contiguous");
    struct result zero = production_seek(other, "-0", -0.0);
    production_success(zero);
    matrix_case("NEGATIVE_ZERO_CANONICAL", "PASS", "real requestedSeconds normalized plus zero and finite actual");
    load(fixture);
    struct result reload = production_seek(other, "2", 2);
    production_success(reload);
    check(reload.generation > after.generation && reload.operation > after.operation,
          "same URI reload reused generation or reset operation counter");
    matrix_case("SAME_URI_NEW_GENERATION", "PASS", "real loadfile boundary advanced generation while operation counter retained");
    load(short_fixture);
    for (int repeat = 0; repeat < 2; repeat++) {
        struct result short_value = production_seek(other, "2", 2);
        production_success(short_value);
        matrix_case(repeat ? "SHORT_3_2_SECOND" : "SHORT_3_2_FIRST", "PASS", "real 32-frame 3.2 second fixture interior seek");
        struct result eof = production_seek(player, "9", 9);
        /* 32 帧、10fps 的原末帧 PTS 是 3.1 秒，不能拿任意内点补 EOF。 */
        production_success_at(eof, 31.0 / 10, 1);
        check(eof.landing == 1 && eof.actual < 3.2, "EOF seek lacks original last-frame landing");
        matrix_case(repeat ? "EOF_LAST_FRAME_SECOND" : "EOF_LAST_FRAME_FIRST", "PASS", "real beyond-end request retained original target with EOF_LAST_FRAME witness");
    }
    int64_t audio_entry = load(audio_fixture);
    for (int repeat = 0; repeat < 2; repeat++) {
        production_success(production_seek(player, "2", 2));
        matrix_case(repeat ? "AUDIO_ONLY_SECOND" : "AUDIO_ONLY_FIRST", "PASS", "real audio-only WAV path with no fabricated VO witness");
    }
    const char *stop[] = {"stop", NULL};
    command(player, stop);
    wait_stop_end(audio_entry);
    struct result idle = production_seek(other, "2", 2);
    check(idle.outcome == 5, "no-load request outcome is not NOT_STARTED");
    check(idle.reason == 3, "no-load request reason is not NO_ACTIVE_LOAD");
    matrix_case("NO_ACTIVE_LOAD", "PASS", "matching STOP END_FILE before structured no-load refusal");
    load(fixture);
    ordinary_queued_same_target();
    ordinary_vo_gate("AF", "3", 3);
    ordinary_vo_gate("AR", "2", 2);
    matrix_case("ORDINARY_COMMAND_COMPATIBILITY", "PASS", "original QQP and separate AF AR gates still reach and return");
}

int main(int argc, char **argv)
{
    bool production = argc == 7 && !strcmp(argv[3], "--production-group");
    if (production) {
        production_mode = true;
        production_group = argv[4];
    }
    bool baseline_trace_only = argc == 4 && !strcmp(argv[3], "--baseline-trace-only");
    bool causal_observation_only = argc == 4 && !strcmp(argv[3], "--causal-observation-only");
    causal_mode = causal_observation_only;
    prepare(argc == 3 || baseline_trace_only || causal_observation_only || production,
            "expected exact library, fixture and optional fixed observation selector");
    setvbuf(stdout, NULL, _IOLBF, 0);
    void *library = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
    prepare(library != NULL, "cannot load real owned library");
#define LOAD(name) do { *(void **)(&api_##name) = dlsym(library, #name); \
    prepare(api_##name != NULL, "missing public symbol " #name); } while (0);
    API_LIST(LOAD)
    if (causal_observation_only || production) {
        LOAD(mpv_get_property_async)
        LOAD(mpv_request_event)
    }
    if (production) {
        LOAD(mpv_abort_async_command)
        LOAD(mpv_command_node_async)
        LOAD(mpv_hook_add)
        LOAD(mpv_hook_continue)
    }
    Dl_info loaded;
    char expected[PATH_MAX], actual[PATH_MAX];
    prepare(realpath(argv[1], expected) && dladdr((void *)api_mpv_create, &loaded) &&
            realpath(loaded.dli_fname, actual) && !strcmp(expected, actual), "loaded libmpv provenance mismatch");
    unsigned long version = api_mpv_client_api_version();
    prepare((version >> 16) == (MPV_CLIENT_API_VERSION >> 16) && version >= MPV_CLIENT_API_VERSION,
            "public client ABI does not match owned headers");
    printf("LIBRARY %s ABI %lu\n", actual, version);
    int pair[2];
    prepare(socketpair(AF_UNIX, SOCK_SEQPACKET, 0, pair) == 0, "cannot create actual gate socket");
    gate_fd = pair[0];
    char fd_text[24];
    snprintf(fd_text, sizeof(fd_text), "%d", pair[1]);
    prepare(setenv("NASPLAYER_SEEK_TEST_DEMUX_FD", fd_text, 1) == 0, "cannot bind gate environment");
    int vo_pair[2];
    prepare(socketpair(AF_UNIX, SOCK_SEQPACKET, 0, vo_pair) == 0, "cannot create independent VO socket");
    vo_fd = vo_pair[0];
    snprintf(fd_text, sizeof(fd_text), "%d", vo_pair[1]);
    prepare(setenv("NASPLAYER_SEEK_TEST_VO_FD", fd_text, 1) == 0, "cannot bind actual VO gate environment");
    int core_pair[2] = {-1, -1};
    if (production) {
        prepare(socketpair(AF_UNIX, SOCK_SEQPACKET, 0, core_pair) == 0, "cannot create real core seam socket");
        core_fd = core_pair[0];
        snprintf(fd_text, sizeof(fd_text), "%d", core_pair[1]);
        prepare(setenv("NASPLAYER_SEEK_TEST_CORE_FD", fd_text, 1) == 0, "cannot bind core test-only socket");
    }
    player = api_mpv_create();
    assert(player);
    const char *options[][2] = {{"config", "no"}, {"idle", "yes"}, {"pause", "yes"},
        {"vo", "null"}, {"ao", "null"}, {"terminal", "no"}, {"keep-open", "yes"},
        {"video-latency-hacks", "yes"}};
    for (size_t i = 0; i < sizeof(options) / sizeof(options[0]); i++)
        prepare(api_mpv_set_option_string(player, options[i][0], options[i][1]) >= 0, "fixture option rejected");
    prepare(api_mpv_initialize(player) >= 0, "real player initialization failed");
    other = api_mpv_create_client(player, "core-s1-independent-client");
    assert(other);
    if (causal_observation_only) {
        prepare(api_mpv_request_event(player, MPV_EVENT_SEEK, 1) >= 0 &&
                api_mpv_request_event(player, MPV_EVENT_PLAYBACK_RESTART, 1) >= 0,
                "cannot enable fresh public events");
        printf("CAUSAL_PROTOCOL %s\n", capability() ? "PRESENT_NOT_EXERCISED" : "NOT_IMPLEMENTED");
    }
    load(argv[2]);
    bool causal_red = false;
    if (production) {
        prepare(capability(), "production command absent; preparation only");
        if (!strcmp(production_group, "wire-positive"))
            production_wire_positive(argv[2], argv[5], argv[6]);
        else if (!strcmp(production_group, "vo-roots")) {
            production_vo_roots();
            production_queued_superseded(argv[2]);
        } else if (!strcmp(production_group, "counters")) {
            production_counters(argv[2]);
            production_active_load_exhaustion(argv[2]);
        }
        else if (!strcmp(production_group, "lifecycle")) {
            production_vo_case("AF", false, true);
            production_vo_case("AR", false, true);
            production_nonlast_destroy("AF");
            production_nonlast_destroy("AR");
            production_abort_handshake(argv[2], 'R', false);
            production_abort_handshake(argv[2], 'H', false);
            production_destroy_before_handshake(argv[2], false);
            production_abort_before_registration(argv[2]);
            production_abort_handshake(argv[2], 'R', true);
            production_abort_handshake(argv[2], 'H', true);
            production_destroy_before_handshake(argv[2], true);
        } else if (!strcmp(production_group, "tail-reentry")) {
            production_completion_reentry(argv[2]);
            production_detach_before_complete(argv[2]);
            production_unload_hook(argv[2]);
            production_empty_eof(argv[2]);
        }
        else if (!strcmp(production_group, "demux-cache")) {
            production_demux_case(false);
            production_demux_case(true);
            production_real_demux_sequences(argv[2], argv[6]);
        } else
            prepare(false, "unknown fixed production group");
        production_unreachable_ledger(production_group);
    } else if (causal_observation_only) {
        causal_boundary(false);
        struct vo_trace warmup = causal_boundary(true);
        causal_red = causal_case(1, "AF", warmup);
        if (!causal_red) {
            warmup = causal_boundary(true);
            causal_red = causal_case(2, "AR", warmup);
        } else {
            printf("CAUSAL_AR NOT_RUN_FIRST_COUNTEREXAMPLE\n");
        }
    } else {
    ordinary_queued_same_target();
    ordinary_vo_gate("AF", "3", 3);
    ordinary_vo_gate("AR", "2", 2);
    /* 基底选择仅观察原真实轨迹，不进入新命令，也不证明业务结清。 */
    if (!baseline_trace_only) {
        prepare(capability(), "new command absent; baseline trace is preparation, not business RED");
        struct result first = seek_result(player, UINT64_C(0x8000000000000001), "2", 2);
        check(first.outcome == 0, "healthy paused seek did not succeed");
        struct result second = seek_result(other, UINT64_MAX, "2", 2);
        check(second.outcome == 0 && second.operation > first.operation && second.generation == first.generation,
              "two clients do not share original core identity domain");
        struct result invalid = seek_result(player, 3, "-1", -1);
        check(invalid.outcome == 5 && invalid.reason == 2, "negative target must be NOT_STARTED/INVALID_TARGET");
        load(argv[2]);
        struct result reloaded = seek_result(other, 4, "3.2", 3.2);
        check(reloaded.outcome == 0 && reloaded.operation == second.operation + 1 &&
              reloaded.generation > second.generation, "same URI reload reused generation or rejection consumed operation");
        printf("NOT_READY VO causal RED; running/continuation/cache roots; cancel/client-destroy/reentry; EOF; counters/exhaustion; reply-before-submit-return\n");
    }
    }
    api_mpv_destroy(other);
    api_mpv_terminate_destroy(player);
    drain_vo_trace();
    prepare(!live_vo_id, "VO allocation survived final terminate");
    close(pair[0]);
    close(pair[1]);
    close(vo_pair[0]);
    close(vo_pair[1]);
    if (core_pair[0] >= 0) {
        close(core_pair[0]);
        close(core_pair[1]);
    }
    dlclose(library);
    if (production) {
        printf("MATRIX_TERMINAL {\"group\":\"%s\",\"lifecycleReturned\":true,"
               "\"passed\":%d,\"notRun\":%d,\"fullMatrix\":\"NOT_READY\"}\n",
               production_group, matrix_pass, matrix_not_run);
    }
    if (causal_observation_only) {
        printf("CAUSAL_TERMINAL {\"status\":\"%s\",\"lifecycleReturned\":true,"
               "\"businessGREEN\":\"NOT_RUN\"}\n",
               causal_red ? "BUSINESS_ASSERTION_LEGACY_HINT_UNSOUND" :
                            "PREPARATION_OBSERVED_NO_COUNTEREXAMPLE");
        return causal_red ? 1 : 0;
    }
    if (baseline_trace_only)
        printf("PREPARATION_ONLY baseline trace observed; business RED/GREEN NOT_RUN\n");
    return 0;
}
