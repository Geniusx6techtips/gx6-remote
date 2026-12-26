// GX6 Remote — Windows host agent (v1 skeleton)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey)
// SPDX-License-Identifier: MIT
//
// Free, unlimited, open-source remote desktop. No account, no session cap.
//
// STATUS: UNTESTED SKELETON. This file was written without a Windows
// toolchain available (no MSVC, no mingw, no zig on the build machine),
// so it has NOT been compiled or run. Build it with Visual Studio 2022
// (see build.bat / README.md) and expect to fix small compile errors.
//
// What is real here:
//   * SendInput mouse / wheel / keyboard (VK + Unicode) injection
//   * DXGI Desktop Duplication init + AcquireNextFrame capture
//   * WIC JPEG encoding of the captured frame
//   * WinHTTP WebSocket client connect / send / receive
//   * Privacy-blank overlay window, kill-switch hotkey, clipboard text
// What is an OUTLINE / TODO:
//   * End-to-end crypto (X25519 + ChaCha20-Poly1305). The relay protocol
//     treats payloads as opaque ciphertext. This skeleton REFUSES to
//     stream unless --allow-plaintext-dev is passed, so it can never
//     silently send your screen in clear text. Wire in libsodium
//     (crypto_kx + crypto_aead_chacha20poly1305) or BCrypt before any
//     real use outside a trusted LAN test.
//   * Full JSON parsing (tiny field extractors only, see JsonGet*).
//   * Pairing-code verification against the relay handshake (the host
//     approval MessageBox is real; comparing the code the controller
//     typed is left to the crypto/handshake layer).
//
// Protocol (shared with the relay + web controller):
//   Relay:  wss://<relay>/ws?role=host&device=<ID>
//   Outer:  JSON control frames (pairing, approval, ping).
//   Inner:  JSON messages, E2E-encrypted, relayed opaquely:
//             {"type":"video","codec":"jpeg","w":1920,"h":1080,"data":"<b64>"}
//             {"type":"mouse","x":0.5,"y":0.5,"button":"left","down":true}
//             {"type":"mouse","x":0.5,"y":0.5,"wheel":-120}
//             {"type":"key","vk":65,"down":true}
//             {"type":"text","text":"hello"}              (Unicode typing)
//             {"type":"clipboard","text":"..."}           (set host clipboard)
//             {"type":"privacy","on":true}                (blank local screen)
//             {"type":"disconnect"}

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif

#include <windows.h>
#include <winhttp.h>
#include <d3d11.h>
#include <dxgi1_2.h>
#include <wincodec.h>
#include <wincrypt.h>   // CryptBinaryToStringA (base64)
#include <shellapi.h>

#include <atomic>
#include <chrono>
#include <cstdarg>
#include <functional>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <thread>
#include <vector>

#pragma comment(lib, "winhttp.lib")
#pragma comment(lib, "d3d11.lib")
#pragma comment(lib, "dxgi.lib")
#pragma comment(lib, "windowscodecs.lib")
#pragma comment(lib, "crypt32.lib")
#pragma comment(lib, "user32.lib")
#pragma comment(lib, "gdi32.lib")
#pragma comment(lib, "ole32.lib")

// ---------------------------------------------------------------- globals
static std::atomic<bool> g_running{true};
static std::atomic<bool> g_approved{false};
static std::atomic<bool> g_privacy{false};
static HWND g_privacyWnd = nullptr;
static HINSTANCE g_hInst = nullptr;

struct Config {
    std::wstring relayHost = L"localhost";
    INTERNET_PORT relayPort = 8080;
    bool useTls = false;
    std::wstring deviceId;
    std::string pairingCode;          // shown to the user; controller must type it
    bool allowPlaintextDev = false;   // explicit opt-in, LAN testing only
    int fps = 15;
    int jpegQuality = 70;             // 1..100
};

// ---------------------------------------------------------------- logging
static void Log(const char* fmt, ...) {
    char buf[1024];
    va_list ap; va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    fprintf(stderr, "[gx6-host] %s\n", buf);
    fflush(stderr);
}

// ------------------------------------------------- tiny JSON field getters
// NOT a JSON parser. Enough to pull flat fields out of inner messages.
// Replace with a real parser (e.g. nlohmann/json single header) in v1.1.
static bool JsonGetString(const std::string& j, const char* key, std::string& out) {
    std::string pat = std::string("\"") + key + "\"";
    size_t p = j.find(pat);
    if (p == std::string::npos) return false;
    p = j.find(':', p + pat.size());
    if (p == std::string::npos) return false;
    p = j.find('"', p);
    if (p == std::string::npos) return false;
    out.clear();
    for (size_t i = p + 1; i < j.size(); ++i) {
        char c = j[i];
        if (c == '\\' && i + 1 < j.size()) {
            char n = j[++i];
            switch (n) {
                case 'n': out += '\n'; break;
                case 't': out += '\t'; break;
                case 'r': out += '\r'; break;
                case '"': out += '"'; break;
                case '\\': out += '\\'; break;
                case '/': out += '/'; break;
                default:  out += n;    break;  // \uXXXX not handled (TODO)
            }
        } else if (c == '"') {
            return true;
        } else {
            out += c;
        }
    }
    return false;
}
static bool JsonGetDouble(const std::string& j, const char* key, double& out) {
    std::string pat = std::string("\"") + key + "\"";
    size_t p = j.find(pat);
    if (p == std::string::npos) return false;
    p = j.find(':', p + pat.size());
    if (p == std::string::npos) return false;
    out = strtod(j.c_str() + p + 1, nullptr);
    return true;
}
static bool JsonGetBool(const std::string& j, const char* key, bool& out) {
    std::string pat = std::string("\"") + key + "\"";
    size_t p = j.find(pat);
    if (p == std::string::npos) return false;
    p = j.find(':', p + pat.size());
    if (p == std::string::npos) return false;
    size_t t = j.find("true", p), f = j.find("false", p);
    if (t == std::string::npos && f == std::string::npos) return false;
    out = (t < f);
    return true;
}
static std::string JsonEscape(const std::string& s) {
    std::string o;
    o.reserve(s.size() + 16);
    for (char c : s) {
        switch (c) {
            case '"':  o += "\\\""; break;
            case '\\': o += "\\\\"; break;
            case '\n': o += "\\n";  break;
            case '\r': o += "\\r";  break;
            case '\t': o += "\\t";  break;
            default:
                if ((unsigned char)c < 0x20) { char b[8]; snprintf(b, sizeof b, "\\u%04x", c); o += b; }
                else o += c;
        }
    }
    return o;
}
static std::string Base64(const BYTE* data, DWORD len) {
    DWORD need = 0;
    if (!CryptBinaryToStringA(data, len, CRYPT_STRING_BASE64 | CRYPT_STRING_NOCRLF, nullptr, &need))
        return {};
    std::string out(need, '\0');
    if (!CryptBinaryToStringA(data, len, CRYPT_STRING_BASE64 | CRYPT_STRING_NOCRLF, &out[0], &need))
        return {};
    out.resize(need > 0 ? need - 1 : 0);  // drop NUL counted by the API
    return out;
}
static std::wstring Utf8ToWide(const std::string& s) {
    if (s.empty()) return {};
    int n = MultiByteToWideChar(CP_UTF8, 0, s.data(), (int)s.size(), nullptr, 0);
    std::wstring w(n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.data(), (int)s.size(), &w[0], n);
    return w;
}
static std::string WideToUtf8(const std::wstring& w) {
    if (w.empty()) return {};
    int n = WideCharToMultiByte(CP_UTF8, 0, w.data(), (int)w.size(), nullptr, 0, nullptr, nullptr);
    std::string s(n, '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.data(), (int)w.size(), &s[0], n, nullptr, nullptr);
    return s;
}

// ------------------------------------------------------------ input inject
// Coordinates arrive normalised 0..1 over the primary monitor. Multi-monitor
// mapping (virtual-desktop coords + MOUSEEVENTF_VIRTUALDESK) is a TODO.
static void InjectMouseMove(double nx, double ny) {
    INPUT in{};
    in.type = INPUT_MOUSE;
    in.mi.dx = (LONG)(nx * 65535.0);
    in.mi.dy = (LONG)(ny * 65535.0);
    in.mi.dwFlags = MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE;
    SendInput(1, &in, sizeof(INPUT));
}
static void InjectMouseButton(const std::string& button, bool down) {
    INPUT in{};
    in.type = INPUT_MOUSE;
    if (button == "right")       in.mi.dwFlags = down ? MOUSEEVENTF_RIGHTDOWN  : MOUSEEVENTF_RIGHTUP;
    else if (button == "middle") in.mi.dwFlags = down ? MOUSEEVENTF_MIDDLEDOWN : MOUSEEVENTF_MIDDLEUP;
    else                         in.mi.dwFlags = down ? MOUSEEVENTF_LEFTDOWN   : MOUSEEVENTF_LEFTUP;
    SendInput(1, &in, sizeof(INPUT));
}
static void InjectWheel(int delta) {  // delta in WHEEL_DELTA units (120/notch)
    INPUT in{};
    in.type = INPUT_MOUSE;
    in.mi.mouseData = (DWORD)delta;
    in.mi.dwFlags = MOUSEEVENTF_WHEEL;
    SendInput(1, &in, sizeof(INPUT));
}
static void InjectKeyVk(int vk, bool down) {
    INPUT in{};
    in.type = INPUT_KEYBOARD;
    in.ki.wVk = (WORD)vk;
    in.ki.dwFlags = down ? 0 : KEYEVENTF_KEYUP;
    // Extended keys (arrows, Insert/Delete/Home/End/PgUp/PgDn, right Ctrl/Alt,
    // numpad Enter, Win keys) need KEYEVENTF_EXTENDEDKEY to land correctly.
    switch (vk) {
        case VK_LEFT: case VK_RIGHT: case VK_UP: case VK_DOWN:
        case VK_INSERT: case VK_DELETE: case VK_HOME: case VK_END:
        case VK_PRIOR: case VK_NEXT: case VK_RCONTROL: case VK_RMENU:
        case VK_LWIN: case VK_RWIN: case VK_DIVIDE:
            in.ki.dwFlags |= KEYEVENTF_EXTENDEDKEY;
            break;
        default: break;
    }
    SendInput(1, &in, sizeof(INPUT));
}
static void InjectText(const std::string& utf8) {
    std::wstring w = Utf8ToWide(utf8);
    std::vector<INPUT> inputs;
    inputs.reserve(w.size() * 2);
    for (wchar_t ch : w) {  // surrogate pairs are sent unit by unit; Windows joins them
        INPUT dn{}; dn.type = INPUT_KEYBOARD;
        dn.ki.wScan = ch; dn.ki.dwFlags = KEYEVENTF_UNICODE;
        INPUT up = dn; up.ki.dwFlags |= KEYEVENTF_KEYUP;
        inputs.push_back(dn);
        inputs.push_back(up);
    }
    if (!inputs.empty())
        SendInput((UINT)inputs.size(), inputs.data(), sizeof(INPUT));
}
static void SetClipboardText(const std::string& utf8) {
    std::wstring w = Utf8ToWide(utf8);
    if (!OpenClipboard(nullptr)) return;
    EmptyClipboard();
    size_t bytes = (w.size() + 1) * sizeof(wchar_t);
    HGLOBAL h = GlobalAlloc(GMEM_MOVEABLE, bytes);
    if (h) {
        void* p = GlobalLock(h);
        memcpy(p, w.c_str(), bytes);
        GlobalUnlock(h);
        if (!SetClipboardData(CF_UNICODETEXT, h)) GlobalFree(h);
    }
    CloseClipboard();
}
static std::string GetClipboardText() {
    if (!OpenClipboard(nullptr)) return {};
    std::string out;
    HANDLE h = GetClipboardData(CF_UNICODETEXT);
    if (h) {
        const wchar_t* p = (const wchar_t*)GlobalLock(h);
        if (p) { out = WideToUtf8(p); GlobalUnlock(h); }
    }
    CloseClipboard();
    return out;
}

// ------------------------------------------------------- privacy blanking
// A topmost, opaque, full-screen overlay so people in the room cannot see
// what the controller is doing. NOTE: this also blanks the DXGI capture on
// some setups (the overlay IS the desktop). Real privacy blanking needs a
// virtual display / indirect display driver — roadmap, see README.
static LRESULT CALLBACK PrivacyWndProc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
    if (msg == WM_PAINT) {
        PAINTSTRUCT ps;
        HDC dc = BeginPaint(hwnd, &ps);
        RECT rc; GetClientRect(hwnd, &rc);
        HBRUSH black = CreateSolidBrush(RGB(0, 0, 0));
        FillRect(dc, &rc, black);
        DeleteObject(black);
        SetBkMode(dc, TRANSPARENT);
        SetTextColor(dc, RGB(200, 200, 200));
        const wchar_t* text = L"GX6 Remote — screen hidden for privacy";
        DrawTextW(dc, text, -1, &rc, DT_CENTER | DT_VCENTER | DT_SINGLELINE);
        EndPaint(hwnd, &ps);
        return 0;
    }
    if (msg == WM_CLOSE) return 0;  // only the controller / kill switch closes it
    return DefWindowProcW(hwnd, msg, wp, lp);
}
static void SetPrivacy(bool on) {
    g_privacy = on;
    if (on && !g_privacyWnd) {
        WNDCLASSW wc{};
        wc.lpfnWndProc = PrivacyWndProc;
        wc.hInstance = g_hInst;
        wc.lpszClassName = L"GX6PrivacyBlank";
        wc.hCursor = LoadCursor(nullptr, IDC_ARROW);
        RegisterClassW(&wc);
        int w = GetSystemMetrics(SM_CXSCREEN), h = GetSystemMetrics(SM_CYSCREEN);
        g_privacyWnd = CreateWindowExW(WS_EX_TOPMOST | WS_EX_TOOLWINDOW,
                                       wc.lpszClassName, L"GX6 Remote",
                                       WS_POPUP, 0, 0, w, h,
                                       nullptr, nullptr, g_hInst, nullptr);
        if (g_privacyWnd) { ShowWindow(g_privacyWnd, SW_SHOW); UpdateWindow(g_privacyWnd); }
    } else if (!on && g_privacyWnd) {
        DestroyWindow(g_privacyWnd);
        g_privacyWnd = nullptr;
    }
}

// ------------------------------------------------------ DXGI capture + WIC
struct Capture {
    ID3D11Device* device = nullptr;
    ID3D11DeviceContext* ctx = nullptr;
    IDXGIOutputDuplication* dupl = nullptr;
    ID3D11Texture2D* staging = nullptr;
    UINT width = 0, height = 0;

    bool Init() {
        D3D_FEATURE_LEVEL levels[] = { D3D_FEATURE_LEVEL_11_0, D3D_FEATURE_LEVEL_10_1 };
        D3D_FEATURE_LEVEL got{};
        HRESULT hr = D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr,
                                       0, levels, 2, D3D11_SDK_VERSION,
                                       &device, &got, &ctx);
        if (FAILED(hr)) { Log("D3D11CreateDevice failed 0x%08lx", hr); return false; }

        IDXGIDevice* dxgiDev = nullptr;
        IDXGIAdapter* adapter = nullptr;
        IDXGIOutput* output = nullptr;
        IDXGIOutput1* output1 = nullptr;
        bool ok = false;
        if (SUCCEEDED(device->QueryInterface(__uuidof(IDXGIDevice), (void**)&dxgiDev)) &&
            SUCCEEDED(dxgiDev->GetAdapter(&adapter)) &&
            SUCCEEDED(adapter->EnumOutputs(0, &output)) &&          // primary output
            SUCCEEDED(output->QueryInterface(__uuidof(IDXGIOutput1), (void**)&output1))) {
            hr = output1->DuplicateOutput(device, &dupl);
            if (SUCCEEDED(hr)) {
                DXGI_OUTDUPL_DESC desc{};
                dupl->GetDesc(&desc);
                width = desc.ModeDesc.Width;
                height = desc.ModeDesc.Height;
                Log("DXGI duplication ready: %ux%u", width, height);
                ok = true;
            } else {
                Log("DuplicateOutput failed 0x%08lx (secure desktop / RDP session?)", hr);
            }
        }
        if (output1) output1->Release();
        if (output) output->Release();
        if (adapter) adapter->Release();
        if (dxgiDev) dxgiDev->Release();
        return ok;
    }

    // Grab one frame into a CPU-readable BGRA buffer. Returns false on
    // timeout (desktop unchanged) — caller just retries next tick.
    bool GrabFrame(std::vector<BYTE>& bgra, UINT& outW, UINT& outH, UINT timeoutMs = 100) {
        if (!dupl) return false;
        IDXGIResource* resource = nullptr;
        DXGI_OUTDUPL_FRAME_INFO info{};
        HRESULT hr = dupl->AcquireNextFrame(timeoutMs, &info, &resource);
        if (hr == DXGI_ERROR_WAIT_TIMEOUT) return false;
        if (FAILED(hr)) {
            Log("AcquireNextFrame failed 0x%08lx — needs re-init (mode change?)", hr);
            return false;  // TODO: tear down + Init() again on DXGI_ERROR_ACCESS_LOST
        }
        bool ok = false;
        ID3D11Texture2D* frame = nullptr;
        if (SUCCEEDED(resource->QueryInterface(__uuidof(ID3D11Texture2D), (void**)&frame))) {
            D3D11_TEXTURE2D_DESC td{};
            frame->GetDesc(&td);
            if (!staging || td.Width != width || td.Height != height) {
                if (staging) { staging->Release(); staging = nullptr; }
                width = td.Width; height = td.Height;
                D3D11_TEXTURE2D_DESC sd = td;
                sd.Usage = D3D11_USAGE_STAGING;
                sd.BindFlags = 0;
                sd.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
                sd.MiscFlags = 0;
                device->CreateTexture2D(&sd, nullptr, &staging);
            }
            if (staging) {
                ctx->CopyResource(staging, frame);
                D3D11_MAPPED_SUBRESOURCE mapped{};
                if (SUCCEEDED(ctx->Map(staging, 0, D3D11_MAP_READ, 0, &mapped))) {
                    outW = width; outH = height;
                    bgra.resize((size_t)width * height * 4);
                    for (UINT y = 0; y < height; ++y) {
                        memcpy(bgra.data() + (size_t)y * width * 4,
                               (BYTE*)mapped.pData + (size_t)y * mapped.RowPitch,
                               (size_t)width * 4);
                    }
                    ctx->Unmap(staging, 0);
                    ok = true;
                }
            }
            frame->Release();
        }
        resource->Release();
        dupl->ReleaseFrame();
        return ok;
    }

    void Shutdown() {
        if (staging) staging->Release();
        if (dupl) dupl->Release();
        if (ctx) ctx->Release();
        if (device) device->Release();
        staging = nullptr; dupl = nullptr; ctx = nullptr; device = nullptr;
    }
};

// Encode BGRA pixels as JPEG via Windows Imaging Component.
static bool EncodeJpegWic(const BYTE* bgra, UINT w, UINT h, int quality,
                          std::vector<BYTE>& jpegOut) {
    IWICImagingFactory* factory = nullptr;
    HRESULT hr = CoCreateInstance(CLSID_WICImagingFactory, nullptr, CLSCTX_INPROC_SERVER,
                                  IID_PPV_ARGS(&factory));
    if (FAILED(hr)) return false;

    IStream* stream = nullptr;
    CreateStreamOnHGlobal(nullptr, TRUE, &stream);
    IWICBitmapEncoder* encoder = nullptr;
    IWICBitmapFrameEncode* frame = nullptr;
    IWICBitmap* bitmap = nullptr;
    IWICFormatConverter* converter = nullptr;
    bool ok = false;

    if (stream &&
        SUCCEEDED(factory->CreateEncoder(GUID_ContainerFormatJpeg, nullptr, &encoder)) &&
        SUCCEEDED(encoder->Initialize(stream, WICBitmapEncoderNoCache)) &&
        SUCCEEDED(encoder->CreateNewFrame(&frame, nullptr))) {
        // JPEG quality property
        IPropertyBag2* props = nullptr;
        if (SUCCEEDED(frame->QueryInterface(IID_PPV_ARGS(&props)))) {
            PROPBAG2 opt{};
            opt.pstrName = (LPOLESTR)L"ImageQuality";
            VARIANT val{}; VariantInit(&val);
            val.vt = VT_R4; val.fltVal = quality / 100.0f;
            props->Write(1, &opt, &val);
            props->Release();
        }
        if (SUCCEEDED(frame->Initialize(nullptr)) &&
            SUCCEEDED(frame->SetSize(w, h)) &&
            SUCCEEDED(factory->CreateBitmapFromMemory(
                w, h, GUID_WICPixelFormat32bppBGRA, w * 4, w * h * 4,
                const_cast<BYTE*>(bgra), &bitmap)) &&
            SUCCEEDED(factory->CreateFormatConverter(&converter)) &&
            SUCCEEDED(converter->Initialize(bitmap, GUID_WICPixelFormat24bppBGR,
                                            WICBitmapDitherTypeNone, nullptr, 0.0,
                                            WICBitmapPaletteTypeCustom))) {
            WICPixelFormatGUID fmt = GUID_WICPixelFormat24bppBGR;
            frame->SetPixelFormat(&fmt);
            if (SUCCEEDED(frame->WriteSource(converter, nullptr)) &&
                SUCCEEDED(frame->Commit()) &&
                SUCCEEDED(encoder->Commit())) {
                HGLOBAL hg = nullptr;
                if (SUCCEEDED(GetHGlobalFromStream(stream, &hg))) {
                    SIZE_T size = GlobalSize(hg);
                    void* p = GlobalLock(hg);
                    jpegOut.assign((BYTE*)p, (BYTE*)p + size);
                    GlobalUnlock(hg);
                    ok = !jpegOut.empty();
                }
            }
        }
    }
    if (converter) converter->Release();
    if (bitmap) bitmap->Release();
    if (frame) frame->Release();
    if (encoder) encoder->Release();
    if (stream) stream->Release();
    factory->Release();
    return ok;
}

// ------------------------------------------------------- WebSocket (WinHTTP)
struct WsClient {
    HINTERNET session = nullptr, connect = nullptr, request = nullptr, ws = nullptr;

    bool Connect(const Config& cfg) {
        session = WinHttpOpen(L"GX6Remote/1.0", WINHTTP_ACCESS_TYPE_DEFAULT_PROXY,
                              WINHTTP_NO_PROXY_NAME, WINHTTP_NO_PROXY_BYPASS, 0);
        if (!session) { Log("WinHttpOpen failed %lu", GetLastError()); return false; }
        connect = WinHttpConnect(session, cfg.relayHost.c_str(), cfg.relayPort, 0);
        if (!connect) { Log("WinHttpConnect failed %lu", GetLastError()); return false; }

        std::wstring path = L"/ws?role=host&device=" + cfg.deviceId;
        DWORD flags = cfg.useTls ? WINHTTP_FLAG_SECURE : 0;
        request = WinHttpOpenRequest(connect, L"GET", path.c_str(), nullptr,
                                     WINHTTP_NO_REFERER, WINHTTP_DEFAULT_ACCEPT_TYPES, flags);
        if (!request) { Log("WinHttpOpenRequest failed %lu", GetLastError()); return false; }

        DWORD upgrade = WINHTTP_OPTION_UPGRADE_TO_WEB_SOCKET;
        if (!WinHttpSetOption(request, WINHTTP_OPTION_UPGRADE_TO_WEB_SOCKET, &upgrade, sizeof(upgrade))) {
            Log("WinHttpSetOption(upgrade) failed %lu", GetLastError());
            return false;
        }
        if (!WinHttpSendRequest(request, WINHTTP_NO_ADDITIONAL_HEADERS, 0,
                                WINHTTP_NO_REQUEST_DATA, 0, 0, 0) ||
            !WinHttpReceiveResponse(request, nullptr)) {
            Log("WebSocket handshake failed %lu", GetLastError());
            return false;
        }
        ws = WinHttpWebSocketCompleteUpgrade(request, 0);
        if (!ws) { Log("WinHttpWebSocketCompleteUpgrade failed %lu", GetLastError()); return false; }
        WinHttpCloseHandle(request); request = nullptr;
        Log("Connected to relay as host (device=%s)", WideToUtf8(cfg.deviceId).c_str());
        return true;
    }

    bool SendText(const std::string& msg) {
        if (!ws) return false;
        // TODO(crypto): encrypt `msg` with the session key and send as a
        // BINARY frame. Plaintext text frames are dev-mode only (see main).
        DWORD rc = WinHttpWebSocketSend(ws, WINHTTP_WEB_SOCKET_UTF8_MESSAGE_BUFFER_TYPE,
                                        (PVOID)msg.data(), (DWORD)msg.size());
        if (rc != ERROR_SUCCESS) { Log("WebSocketSend failed %lu", rc); return false; }
        return true;
    }

    // Blocking receive of one whole message. Returns false when closed.
    bool RecvText(std::string& out) {
        out.clear();
        std::vector<char> buf(64 * 1024);
        for (;;) {
            DWORD read = 0;
            WINHTTP_WEB_SOCKET_BUFFER_TYPE type{};
            DWORD rc = WinHttpWebSocketReceive(ws, buf.data(), (DWORD)buf.size(), &read, &type);
            if (rc != ERROR_SUCCESS) { Log("WebSocketReceive failed %lu", rc); return false; }
            if (type == WINHTTP_WEB_SOCKET_CLOSE_BUFFER_TYPE) return false;
            out.append(buf.data(), read);
            if (type == WINHTTP_WEB_SOCKET_UTF8_MESSAGE_BUFFER_TYPE ||
                type == WINHTTP_WEB_SOCKET_BINARY_MESSAGE_BUFFER_TYPE)
                return true;  // complete message (fragment types loop again)
        }
    }

    void Close() {
        if (ws) {
            WinHttpWebSocketClose(ws, WINHTTP_WEB_SOCKET_SUCCESS_CLOSE_STATUS, nullptr, 0);
            WinHttpCloseHandle(ws); ws = nullptr;
        }
        if (request) WinHttpCloseHandle(request);
        if (connect) WinHttpCloseHandle(connect);
        if (session) WinHttpCloseHandle(session);
        request = connect = session = nullptr;
    }
};

// ------------------------------------------------------------ pairing code
static std::string MakePairingCode() {
    // 6 digits from the system RNG. Shown on the host; the controller types
    // it, and the host user still has to click Approve (see HandleControl).
    unsigned int v = 0;
    HCRYPTPROV prov = 0;
    if (CryptAcquireContextW(&prov, nullptr, nullptr, PROV_RSA_FULL, CRYPT_VERIFYCONTEXT)) {
        CryptGenRandom(prov, sizeof(v), (BYTE*)&v);
        CryptReleaseContext(prov, 0);
    } else {
        v = (unsigned int)GetTickCount64();  // fallback only; CSPRNG expected
    }
    char buf[8];
    snprintf(buf, sizeof(buf), "%06u", v % 1000000);
    return buf;
}
static std::wstring MakeDeviceId() {
    wchar_t name[MAX_COMPUTERNAME_LENGTH + 1];
    DWORD n = MAX_COMPUTERNAME_LENGTH + 1;
    if (GetComputerNameW(name, &n)) return name;
    return L"windows-host";
}

// --------------------------------------------------------- message handling
static void HandleInner(const std::string& msg, WsClient& ws) {
    std::string type;
    if (!JsonGetString(msg, "type", type)) return;

    if (type == "mouse") {
        double x = 0, y = 0, wheel = 0;
        bool hasX = JsonGetDouble(msg, "x", x);
        bool hasY = JsonGetDouble(msg, "y", y);
        if (hasX && hasY) InjectMouseMove(x, y);
        std::string button; bool down = false;
        if (JsonGetString(msg, "button", button) && JsonGetBool(msg, "down", down))
            InjectMouseButton(button, down);
        if (JsonGetDouble(msg, "wheel", wheel) && wheel != 0)
            InjectWheel((int)wheel);
    } else if (type == "key") {
        double vk = 0; bool down = true;
        if (JsonGetDouble(msg, "vk", vk)) {
            JsonGetBool(msg, "down", down);
            InjectKeyVk((int)vk, down);
        }
    } else if (type == "text") {
        std::string text;
        if (JsonGetString(msg, "text", text)) InjectText(text);
    } else if (type == "clipboard") {
        std::string text;
        if (JsonGetString(msg, "text", text)) SetClipboardText(text);
    } else if (type == "clipboard-request") {
        std::string reply = "{\"type\":\"clipboard\",\"text\":\"" +
                            JsonEscape(GetClipboardText()) + "\"}";
        ws.SendText(reply);
    } else if (type == "privacy") {
        bool on = false;
        if (JsonGetBool(msg, "on", on)) SetPrivacy(on);
    } else if (type == "disconnect") {
        Log("Controller disconnected the session");
        g_approved = false;
        SetPrivacy(false);
    } else if (type == "ping") {
        ws.SendText("{\"type\":\"pong\"}");
    }
    // TODO: {"type":"file",...} chunked transfer — protocol reserved,
    // not implemented in this skeleton.
}

static void HandleControl(const std::string& msg, const Config& cfg, WsClient& ws) {
    std::string type;
    if (!JsonGetString(msg, "type", type)) { HandleInner(msg, ws); return; }

    if (type == "pair-request") {
        // A controller wants in. Host approval is mandatory — no silent access.
        // TODO(crypto): verify the pairing code inside the E2E handshake
        // before even showing this prompt.
        std::wstring text = L"A controller is asking to control this PC.\n\n"
                            L"Pairing code on this PC: " + Utf8ToWide(cfg.pairingCode) +
                            L"\n\nOnly approve if you started this session and the "
                            L"controller read that code back to you.";
        int r = MessageBoxW(nullptr, text.c_str(), L"GX6 Remote — approve connection?",
                            MB_YESNO | MB_ICONQUESTION | MB_TOPMOST | MB_SETFOREGROUND);
        g_approved = (r == IDYES);
        ws.SendText(g_approved ? "{\"type\":\"pair-approved\"}"
                               : "{\"type\":\"pair-denied\"}");
        Log(g_approved ? "Session approved by host user" : "Session denied by host user");
        return;
    }
    if (!g_approved) {
        Log("Ignoring '%s' — session not approved", type.c_str());
        return;
    }
    HandleInner(msg, ws);
}

// -------------------------------------------------------------- capture loop
static void CaptureLoop(const Config& cfg, WsClient& ws) {
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    Capture cap;
    if (!cap.Init()) {
        Log("Capture init failed — input-only session");
        CoUninitialize();
        return;
    }
    std::vector<BYTE> bgra, jpeg;
    auto frameTime = std::chrono::milliseconds(1000 / (cfg.fps > 0 ? cfg.fps : 15));
    while (g_running) {
        auto start = std::chrono::steady_clock::now();
        if (g_approved) {
            UINT w = 0, h = 0;
            if (cap.GrabFrame(bgra, w, h, 50) &&
                EncodeJpegWic(bgra.data(), w, h, cfg.jpegQuality, jpeg)) {
                std::string msg = "{\"type\":\"video\",\"codec\":\"jpeg\",\"w\":" +
                                  std::to_string(w) + ",\"h\":" + std::to_string(h) +
                                  ",\"data\":\"" + Base64(jpeg.data(), (DWORD)jpeg.size()) + "\"}";
                if (!ws.SendText(msg)) break;
            }
        }
        auto elapsed = std::chrono::steady_clock::now() - start;
        if (elapsed < frameTime) std::this_thread::sleep_for(frameTime - elapsed);
    }
    cap.Shutdown();
    CoUninitialize();
}

// -------------------------------------------------------------------- main
static void PrintUsage() {
    printf(
        "GX6 Remote — Windows host (v1 skeleton, untested)\n"
        "Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence\n\n"
        "Usage: gx6_host_windows.exe [options]\n"
        "  --relay <host>     Relay hostname        (default: localhost)\n"
        "  --port <n>         Relay port            (default: 8080)\n"
        "  --tls              Use wss:// (TLS)\n"
        "  --device <id>      Device ID             (default: computer name)\n"
        "  --fps <n>          Capture frame rate    (default: 15)\n"
        "  --quality <1-100>  JPEG quality          (default: 70)\n"
        "  --allow-plaintext-dev\n"
        "                     REQUIRED for now: E2E crypto is not wired in\n"
        "                     yet, so the host refuses to stream without\n"
        "                     this flag. Trusted LAN testing only.\n"
        "  --help             This text\n\n"
        "Kill switch: Ctrl+Alt+Shift+Q stops the host immediately.\n");
}

int main(int argc, char** argv) {
    g_hInst = GetModuleHandleW(nullptr);
    Config cfg;
    cfg.deviceId = MakeDeviceId();
    cfg.pairingCode = MakePairingCode();

    for (int i = 1; i < argc; ++i) {
        std::string a = argv[i];
        auto next = [&](const char* what) -> std::string {
            if (i + 1 >= argc) { fprintf(stderr, "Missing value for %s\n", what); exit(2); }
            return argv[++i];
        };
        if (a == "--help" || a == "-h") { PrintUsage(); return 0; }
        else if (a == "--relay") cfg.relayHost = Utf8ToWide(next("--relay"));
        else if (a == "--port") cfg.relayPort = (INTERNET_PORT)atoi(next("--port").c_str());
        else if (a == "--tls") cfg.useTls = true;
        else if (a == "--device") cfg.deviceId = Utf8ToWide(next("--device"));
        else if (a == "--fps") cfg.fps = atoi(next("--fps").c_str());
        else if (a == "--quality") cfg.jpegQuality = atoi(next("--quality").c_str());
        else if (a == "--allow-plaintext-dev") cfg.allowPlaintextDev = true;
        else { fprintf(stderr, "Unknown option: %s\n", a.c_str()); PrintUsage(); return 2; }
    }

    if (!cfg.allowPlaintextDev) {
        fprintf(stderr,
            "Refusing to start: end-to-end encryption (X25519 + ChaCha20-Poly1305)\n"
            "is not wired into this skeleton yet, and GX6 Remote must never stream\n"
            "a screen in clear text by accident.\n"
            "For trusted-LAN development only, re-run with --allow-plaintext-dev.\n");
        return 3;
    }

    printf("GX6 Remote host (Windows skeleton)\n");
    printf("  Device ID:    %s\n", WideToUtf8(cfg.deviceId).c_str());
    printf("  Pairing code: %s  (give this to the controller)\n", cfg.pairingCode.c_str());
    printf("  Relay:        %s://%s:%u/ws?role=host&device=%s\n",
           cfg.useTls ? "wss" : "ws", WideToUtf8(cfg.relayHost).c_str(),
           cfg.relayPort, WideToUtf8(cfg.deviceId).c_str());
    printf("  Kill switch:  Ctrl+Alt+Shift+Q\n");

    // Kill switch hotkey + message pump on its own thread (also services
    // the privacy overlay window).
    std::thread uiThread([] {
        RegisterHotKey(nullptr, 1, MOD_CONTROL | MOD_ALT | MOD_SHIFT, 'Q');
        MSG msg;
        while (g_running && GetMessageW(&msg, nullptr, 0, 0) > 0) {
            if (msg.message == WM_HOTKEY) {
                Log("Kill switch pressed — stopping host");
                g_running = false;
                g_approved = false;
                SetPrivacy(false);
                break;
            }
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
        UnregisterHotKey(nullptr, 1);
    });

    WsClient ws;
    if (!ws.Connect(cfg)) {
        g_running = false;
        PostThreadMessageW(GetThreadId(uiThread.native_handle()), WM_QUIT, 0, 0);
        uiThread.join();
        return 1;
    }
    ws.SendText("{\"type\":\"hello\",\"role\":\"host\",\"platform\":\"windows\","
                "\"version\":\"1.0-skeleton\"}");

    std::thread capture(CaptureLoop, cfg, std::ref(ws));

    std::string msg;
    while (g_running && ws.RecvText(msg)) {
        HandleControl(msg, cfg, ws);
    }

    g_running = false;
    SetPrivacy(false);
    ws.Close();
    if (capture.joinable()) capture.join();
    PostThreadMessageW(GetThreadId(uiThread.native_handle()), WM_QUIT, 0, 0);
    if (uiThread.joinable()) uiThread.join();
    Log("Host stopped");
    return 0;
}
