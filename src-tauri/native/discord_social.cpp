// Built only with the separately supplied, official Discord Social SDK.
#define DISCORDPP_IMPLEMENTATION
#include <discordpp.h>
#include "discord_social.h"

#include <chrono>
#include <memory>
#include <optional>
#include <string>
#include <string_view>

namespace {
using Client = discordpp::Client;
using Result = discordpp::ClientResult;
using TokenType = discordpp::AuthorizationTokenType;
using Clock = std::chrono::steady_clock;
enum Event { Authorizing=1, Connecting, Ready, Idle, Error, PersistRefresh, ForgetRefresh, PresenceApplied };
struct Track { std::string title, artist, album, art; int64_t start, end; };

// A fresh SDK client is created per session. A callback from an old OAuth
// prompt, token exchange or reconnect must never resurrect a signed-out user.
struct Session {
    uint64_t app;
    bp_ds_event event;
    Client client{};
    std::string refresh;
    bool alive=true, connected=false, connecting=false, refreshing=false, prompt=false;
    bool revoking=false;
    bool direct=false;
    unsigned long long media_generation=0;
    std::optional<Track> track;
    Session(uint64_t a, bp_ds_event e) : app(a), event(e) { client.SetApplicationId(app); }
    void emit(Event e, const char* text="") const {
        if (alive) event(e, text, "");
    }
};
using Ptr = std::shared_ptr<Session>;
using Weak = std::weak_ptr<Session>;
struct Bridge {
    uint64_t app;
    bp_ds_event event;
    Ptr active, retired;
    Clock::time_point deadline{};
};

void publish(const Ptr& s) {
    // El puente de escritorio tiene su propio IPC. Android solicita el modo directo al crear la sesión.
    if (!s->alive || (!s->direct && (!s->connected || s->client.GetStatus()!=Client::Status::Ready))) return;
    if (!s->track) { s->client.ClearRichPresence(); return; }
    const auto& t = *s->track;
    discordpp::Activity act;
    act.SetType(discordpp::ActivityTypes::Listening);
    act.SetStatusDisplayType(discordpp::StatusDisplayTypes::Details);
    act.SetDetails(t.title);
    if (!t.artist.empty()) act.SetState(t.artist);
    if (!t.art.empty()) {
        discordpp::ActivityAssets assets;
        assets.SetLargeImage(t.art);
        if (!t.album.empty()) assets.SetLargeText(t.album);
        act.SetAssets(assets);
    }
    if (t.start>0) {
        discordpp::ActivityTimestamps ts;
        ts.SetStart(static_cast<uint64_t>(t.start));
        if (t.end>t.start) ts.SetEnd(static_cast<uint64_t>(t.end));
        act.SetTimestamps(ts);
    }
    const auto seq = s->media_generation;
    s->client.UpdateRichPresence(act, [w=Weak(s), seq](Result r) {
        if (auto p=w.lock(); p && p->alive && seq==p->media_generation) {
            if (r.Successful()) p->emit(PresenceApplied);
            else p->emit(Error,"presence_failed");
        }
    });
}

// Never erase credentials based on a timeout, retryable error or generic 400.
// The documented OAuth response puts "error": "invalid_grant" first; tolerate
// whitespace. An unknown representation is deliberately kept for manual retry.
bool invalid_grant(const Result& r) {
    if (r.Status()!=discordpp::HttpStatusCode::BadRequest) return false;
    if (r.Error()=="invalid_grant") return true;
    const auto raw = r.ResponseBody();
    std::string_view body(raw.data(),raw.size());
    auto eat=[&](std::string_view part) {
        auto n=body.find_first_not_of(" \t\r\n");
        if (n==std::string_view::npos) return false;
        body.remove_prefix(n);
        if (body.substr(0,part.size())!=part) return false;
        body.remove_prefix(part.size()); return true;
    };
    return eat("{") && eat("\"error\"") && eat(":") && eat("\"invalid_grant\"");
}

void revoke_now(const Ptr& s) {
    if (s->refresh.empty()) {
        s->revoking=false; s->event(Error,"revoke_unconfirmed",""); return;
    }
    auto credential=std::move(s->refresh);
    s->client.RevokeToken(s->app,credential,[w=Weak(s)](Result r) {
        if (auto p=w.lock()) {
            p->revoking=false;
            if (r.Successful()) p->event(Idle,"","");
            else p->event(Error,"revoke_unconfirmed","");
        }
    });
}

Client::TokenExchangeCallback exchanged(const Ptr& s, bool renewing) {
    return [w=Weak(s),renewing](Result r, auto access, auto refresh, TokenType type,
                                   int32_t, auto /*scopes*/) {
        auto p=w.lock(); if (!p) return;
        p->refreshing=false;
        if (!p->alive) {
            // Logout while a refresh/exchange is in flight: revoke the NEW
            // credential without installing, saving or connecting with it.
            if (p->revoking) {
                if (r.Successful() && type==TokenType::Bearer) {
                    const auto& credential = refresh.empty() ? access : refresh;
                    if (!credential.empty()) p->refresh.assign(credential.data(),credential.size());
                }
                revoke_now(p);
            }
            return;
        }
        if (!r.Successful()) {
            if (renewing && invalid_grant(r)) {
                p->refresh.clear(); p->emit(ForgetRefresh);
                p->alive=false; // even a synchronous Disconnect callback is stale
                if (p->client.GetStatus()==Client::Status::Ready) p->client.ClearRichPresence();
                p->client.Disconnect();
                p->connected=false; p->connecting=false; p->track.reset();
            } else p->emit(Error,renewing ? "refresh_failed" : "exchange_failed");
            return;
        }
        // Never accept the SDK's raw User credential type; this path is OAuth only.
        if (type!=TokenType::Bearer || access.empty() || (refresh.empty() && p->refresh.empty())) {
            p->emit(Error,"invalid_oauth_response"); return;
        }
        if (!refresh.empty()) {
            p->refresh.assign(refresh.data(),refresh.size());
            p->emit(PersistRefresh,p->refresh.c_str());
        }
        p->client.UpdateToken(TokenType::Bearer, access, [w](Result updated) {
            auto a=w.lock(); if (!a || !a->alive) return;
            if (!updated.Successful()) { a->emit(Error,"update_token_failed"); return; }
            if (a->client.GetStatus()==Client::Status::Disconnected) {
                a->connecting=true; a->emit(Connecting); a->client.Connect();
            }
        });
    };
}

void refresh(const Ptr& s) {
    if (!s->alive || s->refreshing || s->refresh.empty()) return;
    s->refreshing=true;
    s->client.RefreshToken(s->app,s->refresh,exchanged(s,true));
}

void retire(Bridge& b, bool revoke) {
    auto s=b.active;
    if (!s) return;
    s->alive=false;
    if (s->prompt) s->client.AbortAuthorize();
    if (!s->direct && s->client.GetStatus()==Client::Status::Ready) s->client.ClearRichPresence();
    s->track.reset();
    if (s->client.GetStatus()!=Client::Status::Disconnected) s->client.Disconnect();
    b.active.reset();
    if (revoke && (!s->refresh.empty() || s->refreshing)) {
        // Keep this client alive until remote revoke completes; local data is
        // removed immediately by the caller, even if Discord is unreachable.
        b.retired=s; b.deadline=Clock::now()+std::chrono::seconds(5);
        s->revoking=true;
        if (!s->refreshing) revoke_now(s);
    } else s->refresh.clear();
}

Ptr begin(Bridge& b, bool interactive) {
    if (b.retired && b.retired->revoking) {
        b.event(Error,"revoke_pending",""); return {};
    }
    if (b.active && (b.active->prompt || b.active->refreshing || b.active->connected ||
                    b.active->connecting)) return {};
    retire(b,false);
    auto s=std::make_shared<Session>(b.app,b.event);
    b.active=s;
    s->client.SetStatusChangedCallback([w=Weak(s)](Client::Status st, Client::Error err, int32_t) {
        auto p=w.lock(); if (!p || !p->alive) return;
        p->connected=(st==Client::Status::Ready);
        p->connecting=st==Client::Status::Connecting || st==Client::Status::Connected ||
                      st==Client::Status::Reconnecting || st==Client::Status::HttpWait;
        // Rust owns the newest playback snapshot (also while reconnecting).
        // Never replay an older track that may have been paused meanwhile.
        if (p->connected) p->emit(Ready);
        else if (p->connecting) p->emit(Connecting);
        else if (st==Client::Status::Disconnected && !p->prompt && !p->refreshing) {
            if (err==Client::Error::None) p->emit(Idle); else p->emit(Error,"disconnected");
        }
    });
    s->client.SetTokenExpirationCallback([w=Weak(s)] { if (auto p=w.lock()) refresh(p); });
    s->emit(interactive ? Authorizing : Connecting);
    return s;
}
template <typename F> void run(void* h, F fn) noexcept {
    auto b=static_cast<Bridge*>(h);
    if (!b) return;
    try { fn(*b); }
    catch (...) { b->event(Error,"sdk_error",""); }
}
} // namespace

extern "C" void* bp_ds_create(uint64_t app, bp_ds_event event) {
    if (!app || !event) return nullptr;
    try { return new Bridge{app,event,{},{},{}}; } catch (...) { return nullptr; }
}
extern "C" void* bp_ds_create_direct(uint64_t app, bp_ds_event event) {
    auto b=std::unique_ptr<Bridge>(static_cast<Bridge*>(bp_ds_create(app,event)));
    if (!b) return nullptr;
    try {
        b->active=std::make_shared<Session>(app,event);
        b->active->direct=true;
        return b.release();
    } catch (...) { return nullptr; }
}
extern "C" void bp_ds_login(void* h) {
    run(h,[](Bridge& b) {
        auto s=begin(b,true); if (!s) return;
        auto code=s->client.CreateAuthorizationCodeVerifier();
        discordpp::AuthorizationArgs args;
        args.SetClientId(s->app);
        args.SetScopes("openid sdk.social_layer_presence");
        args.SetCodeChallenge(code.Challenge());
        s->prompt=true;
        s->client.Authorize(args,[w=Weak(s), verifier=code.Verifier()](Result r, auto auth_code, auto redirect) {
            auto p=w.lock(); if (!p || !p->alive) return;
            p->prompt=false;
            if (!r.Successful()) { p->emit(Error,"authorization_failed"); return; }
            p->refreshing=true; p->emit(Connecting);
            p->client.GetToken(p->app,auth_code,verifier,redirect,exchanged(p,false));
        });
    });
}
extern "C" void bp_ds_restore(void* h, const char* token) {
    run(h,[&](Bridge& b) {
        if (!token || !*token) return;
        auto s=begin(b,false); if (!s) return;
        s->refresh=token; refresh(s);
    });
}
extern "C" void bp_ds_logout(void* h) {
    run(h,[](Bridge& b){
        retire(b,true);
        if (!b.retired || !b.retired->revoking) b.event(Idle,"","");
    });
}
extern "C" void bp_ds_revoke_stored(void* h, const char* refresh_token) {
    run(h,[&](Bridge& b){
        if (b.retired && b.retired->revoking) return; // still awaiting prior logout
        if (!b.active) b.active=std::make_shared<Session>(b.app,b.event);
        // Prefer a just-rotated in-memory credential over an older keyring copy.
        if (b.active->refresh.empty() && refresh_token) b.active->refresh=refresh_token;
        retire(b,true);
        if (!b.retired || !b.retired->revoking) b.event(Idle,"","");
    });
}
extern "C" void bp_ds_pump(void* h) {
    run(h,[](Bridge& b){
        discordpp::RunCallbacks();
        if (b.retired && (!b.retired->revoking || Clock::now()>=b.deadline)) {
            if (b.retired->revoking) b.event(Error,"revoke_unconfirmed","");
            b.retired.reset();
        }
    });
}
extern "C" void bp_ds_clear(void* h) {
    run(h,[](Bridge& b){ if (b.active) {
        b.active->track.reset(); ++b.active->media_generation; publish(b.active);
    } });
}
extern "C" void bp_ds_activity(void* h, const char* title,const char* artist,
                                const char* album,const char* https_art,int64_t start,int64_t end) {
    run(h,[&](Bridge& b){
        if (!b.active || !title || !*title) return;
        std::string_view art=https_art ? https_art : "";
        // Rust validates the remote URL; never fall back to publishing a local
        // path, blob URL or Tauri asset URL if the caller omits it.
        if (art.substr(0,8)!="https://") art={};
        b.active->track=Track{title,artist ? artist:"",album ? album:"",
                              std::string(art),start,end};
        ++b.active->media_generation; publish(b.active);
    });
}
extern "C" void bp_ds_destroy(void* h) {
    if (!h) return;
    run(h,[](Bridge& b){ retire(b,false); });
    delete static_cast<Bridge*>(h);
}
