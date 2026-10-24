#define _GNU_SOURCE
#include <mpv/client.h>
#include <assert.h>
#include <dlfcn.h>
#include <errno.h>
#include <inttypes.h>
#include <limits.h>
#include <math.h>
#include <poll.h>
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

static int gate_fd, vo_fd;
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
    prepare(api_mpv_command(client, args) >= 0, "public command failed");
}

static mpv_event *event(mpv_handle *client, double wait)
{
    mpv_event *result = api_mpv_wait_event(client, wait);
    assert(result);
    prepare(result->event_id != MPV_EVENT_QUEUE_OVERFLOW && result->event_id != MPV_EVENT_SHUTDOWN,
            "event overflow or unexpected shutdown");
    return result;
}

static void load(const char *fixture)
{
    /* FILE_LOADED 必须属于这一次公开 load，不借用上轮事件。 */
    while (event(player, 0)->event_id != MPV_EVENT_NONE) {}
    const char *args[] = {"loadfile", fixture, "replace", NULL};
    command(player, args);
    double until = now() + 8;
    for (;;) {
        prepare(now() < until, "current load did not reach FILE_LOADED");
        mpv_event *reply = event(player, .01);
        prepare(reply->event_id != MPV_EVENT_END_FILE, "fixture load ended before FILE_LOADED");
        if (reply->event_id == MPV_EVENT_FILE_LOADED)
            break;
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
    ssize_t count = recv(gate_fd, text, sizeof(text) - 1, 0);
    prepare(count > 0 && sscanf(text, "%c %lf %d", phase, pts, flags) == 3, "malformed real trace");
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
};
static uint64_t live_vo_id;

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
    int ready = poll(&descriptor, 1, timeout_ms);
    prepare(ready >= 0, "VO socket poll failed");
    if (!ready)
        return 0;
    char packet[256] = {0}, values[6][24];
    ssize_t count = recv(vo_fd, packet, sizeof(packet) - 1, MSG_TRUNC);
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
    prepare(entry->vo_id && !entry->owner && !entry->incarnation && !(entry->flags & ~UINT64_C(311)),
            "VO trace violates baseline identity/flags contract");
    if (entry->phase == 'C') {
        prepare(!live_vo_id, "overlapping unexpected VO allocation");
        live_vo_id = entry->vo_id;
    } else {
        prepare(live_vo_id == entry->vo_id, "trace belongs to unobserved or stale VO allocation");
        if (entry->phase == 'Z')
            live_vo_id = 0;
    }
    return 1;
}

static void drain_vo_trace(void)
{
    struct vo_trace entry;
    while (vo_trace_read(&entry, 0)) {}
}

static bool same_vo_tuple(struct vo_trace a, struct vo_trace b)
{
    return a.vo_id == b.vo_id && a.reset_cut == b.reset_cut && a.frame_id == b.frame_id;
}

static void ordinary_vo_gate(const char *arm, const char *target, double seconds)
{
    /* 只验证 High V3 的真实锁外调用；没有 owner，不能把 tuple 贴成本请求 B。 */
    drain_vo_trace();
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
            if (frame)
                prepare((entry.flags & 16) && entry.frame_id && same_vo_tuple(queued, entry) &&
                        same_vo_tuple(local, entry), "held frame lacks original queue/local tuple");
            else
                prepare((entry.flags & 32) && !entry.frame_id && entry.reset_cut &&
                        same_vo_tuple(batch, entry) && same_vo_tuple(requested, entry),
                        "held RESET lacks original request/batch cut");
            break;
        }
    }
    /* 先放行原调用，不跨锁等待属性，不让 test gate timeout 冒充根退役。 */
    prepare(send(vo_fd, "R", 1, MSG_NOSIGNAL) == 1, "cannot release selected VO gate");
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

struct result { uint64_t operation, generation, accepted, terminal; int outcome, reason; };
static struct result validate(mpv_node *node, double requested)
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
    check(field[REQUESTED]->format == MPV_FORMAT_DOUBLE && field[REQUESTED]->u.double_ == requested,
          "requested seconds changed");
    const char *landings[] = {"POINT", "EOF_LAST_FRAME", "EOF_WITHOUT_FRAME", "NONE"};
    int landing = member(field[LANDING]->u.string, landings, 4);
    check(landing >= 0, "unknown landing");
    struct result value = {.outcome = outcome, .reason = reason};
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
        value = validate(&((mpv_event_command *)reply->data)->result, requested);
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

int main(int argc, char **argv)
{
    prepare(argc == 3, "expected exact libmpv path and owned fixture");
    setvbuf(stdout, NULL, _IOLBF, 0);
    void *library = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
    prepare(library != NULL, "cannot load real owned library");
#define LOAD(name) do { *(void **)(&api_##name) = dlsym(library, #name); \
    prepare(api_##name != NULL, "missing public symbol " #name); } while (0);
    API_LIST(LOAD)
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
    load(argv[2]);
    ordinary_queued_same_target();
    ordinary_vo_gate("AF", "3", 3);
    ordinary_vo_gate("AR", "2", 2);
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
    api_mpv_destroy(other);
    api_mpv_terminate_destroy(player);
    close(pair[0]);
    close(pair[1]);
    close(vo_pair[0]);
    close(vo_pair[1]);
    dlclose(library);
    return 0;
}
