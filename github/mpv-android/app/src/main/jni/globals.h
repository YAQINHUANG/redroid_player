#pragma once

#include <atomic>
#include <cstdint>
#include <mutex>

extern JavaVM *g_vm;
extern mpv_handle *g_mpv;
extern std::atomic<bool> g_event_thread_request_exit;
extern std::mutex g_seek_entry_mutex;
extern std::atomic<uint64_t> g_seek_entry_epoch;
