// The caller owns a single handle on a dedicated SDK thread. Pump regularly.
// Callbacks run inside SDK calls/pump. Strings are borrowed only until return;
// callbacks enqueue work and must not re-enter this interface.
#pragma once
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
typedef void (*bp_ds_event)(int, const char*, const char*);
void* bp_ds_create(uint64_t app, bp_ds_event event);
void* bp_ds_create_direct(uint64_t app, bp_ds_event event);
void bp_ds_pump(void*);
void bp_ds_login(void*);
void bp_ds_restore(void*, const char* refresh_token);
void bp_ds_logout(void*);
void bp_ds_revoke_stored(void*, const char* refresh_token);
void bp_ds_activity(void*, const char* title, const char* artist, const char* album,
                    const char* https_art, int64_t start_sec, int64_t end_sec);
void bp_ds_clear(void*);
void bp_ds_destroy(void*);
#ifdef __cplusplus
}
#endif
