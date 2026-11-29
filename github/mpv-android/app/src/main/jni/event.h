#pragma once

#include <stdint.h>

struct mpv_handle;

struct MpvEventContext {
    mpv_handle *handle;
    int64_t instance_owner_id;
};

void *event_thread(void *arg);
