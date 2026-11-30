#include <stdio.h>
#include <string.h>

#include <string>
#include <vector>

#include "../DuckyESP/ButtonDebouncer.h"
#include "../DuckyESP/CommandProtocol.h"
#include "../DuckyESP/Crc.h"
#include "../DuckyESP/Crypto.h"
#include "../DuckyESP/DeviceConfig.h"
#include "../DuckyESP/DeviceStateManager.h"
#include "../DuckyESP/ExecStateMachine.h"
#include "../DuckyESP/KeyboardLayout.h"
#include "../DuckyESP/OutputRouter.h"
#include "../DuckyESP/Protocol.h"
#include "../DuckyESP/ScriptExecutor.h"
#include "../DuckyESP/ScriptParser.h"
#include "../DuckyESP/ScriptStore.h"

using namespace duckyesp;

static int g_checks = 0;
static int g_failures = 0;

#define CHECK(cond)                                                          \
    do {                                                                     \
        g_checks++;                                                          \
        if (!(cond)) {                                                       \
            g_failures++;                                                    \
            printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);           \
        }                                                                    \
    } while (0)

static std::string hex(const uint8_t* d, size_t n) {
    static const char* h = "0123456789abcdef";
    std::string s;
    for (size_t i = 0; i < n; i++) {
        s += h[d[i] >> 4];
        s += h[d[i] & 15];
    }
    return s;
}

struct Report {
    uint8_t mods;
    uint8_t key;
};

class FakeSink : public HidSink {
public:
    std::vector<Report> reports;
    bool isBlocked = false;
    int releases = 0;
    bool sendReport(uint8_t modifiers, const uint8_t keys[6]) override {
        if (isBlocked) {
            return false;
        }
        reports.push_back({modifiers, keys[0]});
        return true;
    }
    void releaseAll() override { releases++; }
    bool blocked() const override { return isBlocked; }
    void block() override { isBlocked = true; }
    void unblock() override { isBlocked = false; }
    std::vector<Report> presses() const {
        std::vector<Report> out;
        for (const Report& r : reports) {
            if (r.key != 0 || r.mods != 0) {
                out.push_back(r);
            }
        }
        return out;
    }
};

class FakePlatform : public Platform {
public:
    uint8_t counter = 1;
    bool usb = true;
    int configChanges = 0;
    void randomBytes(uint8_t* out, size_t len) override {
        for (size_t i = 0; i < len; i++) {
            out[i] = counter++;
        }
    }
    bool usbReady() const override { return usb; }
    uint8_t batteryPercent() const override { return 255; }
    void onConfigChanged(const DeviceConfig&) override { configChanges++; }
    std::vector<HostInfo> hosts;
    size_t listHosts(HostInfo* out, size_t capacity) override {
        size_t n = 0;
        for (const HostInfo& h : hosts) {
            if (n < capacity) {
                out[n++] = h;
            }
        }
        return n;
    }
    bool kickHost(const uint8_t address[6]) override {
        for (size_t i = 0; i < hosts.size(); i++) {
            if (memcmp(hosts[i].address, address, 6) == 0) {
                hosts.erase(hosts.begin() + static_cast<long>(i));
                return true;
            }
        }
        return false;
    }
    size_t kickAllHosts() override {
        size_t n = hosts.size();
        hosts.clear();
        return n;
    }
};

class FakeStore : public ConfigStore {
public:
    DeviceConfig config;
    Credentials creds;
    bool hasConfig = false;
    FakeStore() {
        setDefaultConfig(config);
        memset(&creds, 0, sizeof(creds));
    }
    bool loadConfig(DeviceConfig& c) override {
        if (!hasConfig) return false;
        c = config;
        return true;
    }
    bool saveConfig(const DeviceConfig& c) override {
        config = c;
        hasConfig = true;
        return true;
    }
    bool loadCredentials(Credentials& c) override {
        if (!creds.valid) return false;
        c = creds;
        return true;
    }
    bool saveCredentials(const Credentials& c) override {
        creds = c;
        return true;
    }
};

class CaptureResponder : public Responder {
public:
    std::vector<std::vector<uint8_t>> frames;
    bool send(const uint8_t* frame, size_t len) override {
        frames.emplace_back(frame, frame + len);
        return true;
    }
    FrameView view(size_t i) {
        FrameView f;
        DecodeResult r = decodeFrame(frames[i].data(), frames[i].size(), f);
        CHECK(r == DecodeResult::Ok);
        return f;
    }
    FrameView last() { return view(frames.size() - 1); }
    void clear() { frames.clear(); }
};

static void testCrc() {
    const char* s = "123456789";
    CHECK(crc32Ieee(reinterpret_cast<const uint8_t*>(s), 9) == 0xCBF43926u);
    CHECK(crc16Ccitt(reinterpret_cast<const uint8_t*>(s), 9) == 0x29B1);
}

static void testCrypto() {
    uint8_t out[32];
    sha256(reinterpret_cast<const uint8_t*>("abc"), 3, out);
    CHECK(hex(out, 32) == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    const char* msg = "The quick brown fox jumps over the lazy dog";
    hmacSha256(reinterpret_cast<const uint8_t*>("key"), 3, reinterpret_cast<const uint8_t*>(msg), strlen(msg), out);
    CHECK(hex(out, 32) == "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
    pbkdf2HmacSha256(reinterpret_cast<const uint8_t*>("password"), 8, reinterpret_cast<const uint8_t*>("salt"), 4, 2, out, 32);
    CHECK(hex(out, 32) == "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43");
    uint8_t salt[16];
    for (int i = 0; i < 16; i++) salt[i] = static_cast<uint8_t>(i);
    deriveKeyFromPin("123456", 6, salt, out);
    CHECK(hex(out, 32) == "a9660861d611d46a191971eccf0cc895ee7cd58091c1973ee6d60a5c4f304219");
    uint8_t a[4] = {1, 2, 3, 4};
    uint8_t b[4] = {1, 2, 3, 4};
    CHECK(constantTimeEqual(a, b, 4));
    b[3] = 9;
    CHECK(!constantTimeEqual(a, b, 4));
}

static void testFrames() {
    uint8_t payload[3] = {1, 2, 3};
    uint8_t buf[kMaxFrameBytes];
    size_t n = encodeFrame(OP_GET_INFO, 7, payload, 3, buf, sizeof(buf));
    CHECK(n == kFrameHeaderSize + 3 + kFrameCrcSize);
    FrameView f;
    CHECK(decodeFrame(buf, n, f) == DecodeResult::Ok);
    CHECK(f.opcode == OP_GET_INFO && f.seq == 7 && f.payloadLen == 3 && f.payload[2] == 3);
    buf[7] ^= 0x01;
    CHECK(decodeFrame(buf, n, f) == DecodeResult::BadCrc);
    buf[7] ^= 0x01;
    CHECK(decodeFrame(buf, n - 1, f) == DecodeResult::BadLength);
    CHECK(decodeFrame(buf, 4, f) == DecodeResult::TooShort);
    buf[0] = 0;
    CHECK(decodeFrame(buf, n, f) == DecodeResult::BadMagic);
    buf[0] = kFrameMagic;
    buf[1] = 9;
    CHECK(decodeFrame(buf, n, f) == DecodeResult::BadVersion);
    uint8_t big[kMaxPayloadBytes + 1];
    CHECK(encodeFrame(OP_ACK, 1, big, sizeof(big), buf, sizeof(buf)) == 0);
    CHECK(encodeFrame(OP_ACK, 1, nullptr, 0, buf, 4) == 0);

    uint8_t wbuf[4];
    PayloadWriter w(wbuf, sizeof(wbuf));
    w.u32(0x01020304);
    CHECK(w.ok() && wbuf[0] == 4 && wbuf[3] == 1);
    w.u8(1);
    CHECK(!w.ok());
    PayloadReader r(wbuf, 4);
    CHECK(r.u16() == 0x0304 && r.u16() == 0x0102 && r.ok());
    r.u8();
    CHECK(!r.ok());
}

static KeyStroke key(Layout l, uint32_t cp) {
    KeyStroke ks{0, 0, false};
    CHECK(lookupKey(l, cp, ks));
    return ks;
}

static void testLayouts() {
    CHECK(key(Layout::EN, 'a').usage == 0x04 && key(Layout::EN, 'a').modifiers == 0);
    CHECK(key(Layout::EN, 'A').modifiers == kModLeftShift);
    CHECK(key(Layout::EN, 'z').usage == 0x1D);
    CHECK(key(Layout::DE, 'z').usage == 0x1C);
    CHECK(key(Layout::DE, 'y').usage == 0x1D);
    CHECK(key(Layout::EN, '@').modifiers == kModLeftShift && key(Layout::EN, '@').usage == 0x1F);
    CHECK(key(Layout::DE, '@').modifiers == kModAltGr && key(Layout::DE, '@').usage == 0x14);
    CHECK(key(Layout::DE, '"').usage == 0x1F && key(Layout::DE, '"').modifiers == kModLeftShift);
    CHECK(key(Layout::DE, '/').usage == 0x24 && key(Layout::DE, '/').modifiers == kModLeftShift);
    CHECK(key(Layout::DE, 0x00FC).usage == 0x2F);
    CHECK(key(Layout::DE, 0x00DF).usage == 0x2D);
    CHECK(key(Layout::DE, 0x20AC).modifiers == kModAltGr);
    CHECK(key(Layout::DE, '\\').modifiers == kModAltGr && key(Layout::DE, '\\').usage == 0x2D);
    CHECK(key(Layout::DE, '^').dead);
    CHECK(key(Layout::DE, '#').usage == 0x32);
    CHECK(key(Layout::DE, '|').usage == 0x64 && key(Layout::DE, '|').modifiers == kModAltGr);
    CHECK(key(Layout::DE, '-').usage == 0x38);
    CHECK(key(Layout::EN, '-').usage == 0x2D);
    CHECK(key(Layout::EN, '\n').usage == 0x28);
    KeyStroke ks;
    CHECK(!lookupKey(Layout::EN, 0x00FC, ks));
    CHECK(!lookupKey(Layout::EN, 0x20AC, ks));
    Layout l;
    CHECK(layoutFromId(1, l) && l == Layout::DE);
    CHECK(!layoutFromId(2, l));
}

static bool parse(const char* line, Layout l, bool rep, Command& c, ParseError& e) {
    return parseLine(line, strlen(line), l, rep, c, e);
}

static void testParser() {
    Command c;
    ParseError e;
    CHECK(parse("", Layout::EN, false, c, e) && c.type == CommandType::Nop);
    CHECK(parse("REM hello", Layout::EN, false, c, e) && c.type == CommandType::Nop);
    CHECK(parse("STRING Hello World", Layout::EN, false, c, e) && c.type == CommandType::Text && c.textLen == 11);
    CHECK(parse("STRING  two", Layout::EN, false, c, e) && c.textLen == 4);
    CHECK(!parse("STRING", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(parse("STRINGLN", Layout::EN, false, c, e) && c.type == CommandType::TextLine && c.textLen == 0);
    CHECK(!parse("STRING caf\xC3\xA9", Layout::EN, false, c, e) && e.code == SERR_UNMAPPABLE_CHARACTER);
    CHECK(parse("STRING gr\xC3\xBC", Layout::DE, false, c, e));
    CHECK(!parse("STRING \xFF", Layout::EN, false, c, e) && e.code == SERR_INVALID_ENCODING);
    CHECK(parse("DELAY 500", Layout::EN, false, c, e) && c.type == CommandType::Delay && c.value == 500);
    CHECK(!parse("DELAY", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(!parse("DELAY abc", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(!parse("DELAY 0", Layout::EN, false, c, e) && e.code == SERR_VALUE_OUT_OF_RANGE);
    CHECK(!parse("DELAY 99999999999", Layout::EN, false, c, e) && e.code == SERR_VALUE_OUT_OF_RANGE);
    CHECK(parse("ENTER", Layout::EN, false, c, e) && c.usage == 0x28 && c.hasKey);
    CHECK(!parse("ENTER now", Layout::EN, false, c, e) && e.code == SERR_UNEXPECTED_ARGUMENT);
    CHECK(parse("CTRL c", Layout::EN, false, c, e) && c.modifiers == kModLeftCtrl && c.usage == 0x06);
    CHECK(parse("CTRL C", Layout::EN, false, c, e) && c.modifiers == kModLeftCtrl && c.usage == 0x06);
    CHECK(parse("CTRL z", Layout::DE, false, c, e) && c.usage == 0x1C);
    CHECK(parse("CTRL-ALT DELETE", Layout::EN, false, c, e) && c.modifiers == (kModLeftCtrl | kModLeftAlt) && c.usage == 0x4C);
    CHECK(parse("GUI", Layout::EN, false, c, e) && c.modifiers == kModLeftGui && !c.hasKey);
    CHECK(parse("GUI r", Layout::EN, false, c, e) && c.usage == 0x15);
    CHECK(parse("ALT F4", Layout::EN, false, c, e) && c.usage == 0x3D);
    CHECK(parse("SHIFT-GUI s", Layout::EN, false, c, e));
    CHECK(!parse("CTRL-CTRL c", Layout::EN, false, c, e) && e.code == SERR_UNKNOWN_COMMAND);
    CHECK(!parse("CTRL abc", Layout::EN, false, c, e) && e.code == SERR_INVALID_KEY_COMBINATION);
    CHECK(!parse("FOO", Layout::EN, false, c, e) && e.code == SERR_UNKNOWN_COMMAND);
    CHECK(!parse("string hi", Layout::EN, false, c, e) && e.code == SERR_UNKNOWN_COMMAND);
    CHECK(!parse("REPEAT 3", Layout::EN, false, c, e) && e.code == SERR_REPEAT_WITHOUT_TARGET);
    CHECK(parse("REPEAT 3", Layout::EN, true, c, e) && c.type == CommandType::Repeat && c.value == 3);
    CHECK(!parse("REPEAT 5000", Layout::EN, true, c, e) && e.code == SERR_VALUE_OUT_OF_RANGE);
    std::string longLine(kMaxLineBytes + 1, 'a');
    CHECK(!parse(longLine.c_str(), Layout::EN, false, c, e) && e.code == SERR_LINE_TOO_LONG);
    CHECK(parse("  \tENTER", Layout::EN, false, c, e) && c.type == CommandType::Key);

    const char* script = "REM x\nSTRING hi\nREPEAT 2\nREPEAT 2\nBOGUS\r\nDELAY 5\n";
    ValidationReport rep;
    validateScript(script, strlen(script), Layout::EN, rep);
    CHECK(rep.lineCount == 6);
    CHECK(rep.errorCount == 2);
    CHECK(rep.issues[0].line == 4 && rep.issues[0].code == SERR_REPEAT_WITHOUT_TARGET);
    CHECK(rep.issues[1].line == 5 && rep.issues[1].code == SERR_UNKNOWN_COMMAND);
    CHECK(countScriptLines("", 0) == 0);
    CHECK(countScriptLines("a\n", 2) == 1);
    CHECK(countScriptLines("a\n\nb", 4) == 3);
}

static void testStateMachine() {
    ExecStateMachine m;
    CHECK(m.state() == ExecState::Idle);
    CHECK(!m.apply(ExecEvent::Start));
    CHECK(m.apply(ExecEvent::BeginTransfer) && m.state() == ExecState::Receiving);
    CHECK(m.apply(ExecEvent::TransferComplete) && m.state() == ExecState::Ready);
    CHECK(m.apply(ExecEvent::Start) && m.state() == ExecState::Running);
    CHECK(m.apply(ExecEvent::Pause) && m.state() == ExecState::Paused);
    CHECK(m.apply(ExecEvent::Resume) && m.state() == ExecState::Running);
    CHECK(m.apply(ExecEvent::Abort) && m.state() == ExecState::Aborted);
    CHECK(m.apply(ExecEvent::Start) && m.state() == ExecState::Running);
    CHECK(m.apply(ExecEvent::Finished) && m.state() == ExecState::Completed);
    CHECK(m.apply(ExecEvent::Start) && m.apply(ExecEvent::Stop) && m.state() == ExecState::Stopped);
    CHECK(m.apply(ExecEvent::Start) && m.apply(ExecEvent::Fail) && m.state() == ExecState::Error);
    CHECK(m.apply(ExecEvent::BeginTransfer) && m.apply(ExecEvent::TransferFailed) && m.state() == ExecState::Idle);
    CHECK(m.apply(ExecEvent::Abort) && m.state() == ExecState::Idle);
    CHECK(!m.apply(ExecEvent::Pause));
    CHECK(m.apply(ExecEvent::Reset) && m.state() == ExecState::Idle);
}

struct ExecFixture {
    FakeSink sink;
    ExecStateMachine machine;
    ScriptExecutor exec;
    std::string text;
    ExecFixture() : exec(sink, machine) {}
    void load(const std::string& t, Layout l = Layout::EN, uint16_t delay = 5) {
        text = t;
        machine.apply(ExecEvent::BeginTransfer);
        machine.apply(ExecEvent::TransferComplete);
        exec.load(text.c_str(), text.size(), l, delay);
        exec.setOptions(0, true);
    }
    uint32_t runAll(uint32_t now = 0, uint32_t limit = 100000) {
        exec.start(now);
        while (machine.state() == ExecState::Running && now < limit) {
            exec.tick(now);
            now++;
        }
        return now;
    }
};

static void testExecutor() {
    {
        ExecFixture f;
        f.load("STRING Hi!\nENTER\nCTRL c\n");
        uint32_t end = f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        std::vector<Report> p = f.sink.presses();
        CHECK(p.size() == 5);
        CHECK(p[0].mods == kModLeftShift && p[0].key == 0x0B);
        CHECK(p[1].mods == 0 && p[1].key == 0x0C);
        CHECK(p[2].mods == kModLeftShift && p[2].key == 0x1E);
        CHECK(p[3].key == 0x28);
        CHECK(p[4].mods == kModLeftCtrl && p[4].key == 0x06);
        CHECK(f.exec.progressPermille() == 1000);
        CHECK(f.exec.elapsedMs(end) > 0);
    }
    {
        ExecFixture f;
        f.load("STRINGLN ab\n");
        f.runAll();
        std::vector<Report> p = f.sink.presses();
        CHECK(p.size() == 3 && p[0].key == 0x04 && p[1].key == 0x05 && p[2].key == 0x28);
    }
    {
        ExecFixture f;
        f.load("STRING a\nREPEAT 3\n");
        f.runAll();
        CHECK(f.sink.presses().size() == 4);
    }
    {
        ExecFixture f;
        f.load("TAB\nREPEAT 2\nENTER\n");
        f.runAll();
        std::vector<Report> p = f.sink.presses();
        CHECK(p.size() == 4 && p[0].key == 0x2B && p[2].key == 0x2B && p[3].key == 0x28);
    }
    {
        ExecFixture f;
        f.load("STRING z\n", Layout::DE);
        f.runAll();
        CHECK(f.sink.presses().size() == 1 && f.sink.presses()[0].key == 0x1C);
    }
    {
        ExecFixture f;
        f.load("STRING ^\n", Layout::DE);
        f.runAll();
        std::vector<Report> p = f.sink.presses();
        CHECK(p.size() == 2 && p[0].key == 0x35 && p[1].key == 0x2C);
    }
    {
        ExecFixture f;
        f.load("DELAY 100\nENTER\n");
        f.exec.start(0);
        f.exec.tick(0);
        CHECK(f.sink.presses().empty());
        f.exec.tick(99);
        CHECK(f.sink.presses().empty());
        f.exec.tick(100);
        f.exec.tick(101);
        CHECK(f.sink.presses().size() == 1);
    }
    {
        ExecFixture f;
        f.load("STRING abcdef\n", Layout::EN, 10);
        f.exec.start(0);
        f.exec.tick(0);
        f.exec.tick(10);
        size_t before = f.sink.presses().size();
        CHECK(f.exec.pause(11));
        CHECK(f.machine.state() == ExecState::Paused);
        for (uint32_t t = 12; t < 500; t++) f.exec.tick(t);
        CHECK(f.sink.presses().size() == before);
        CHECK(f.exec.resume(500));
        for (uint32_t t = 500; t < 700; t++) f.exec.tick(t);
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK(f.sink.presses().size() == 6);
        CHECK(f.exec.elapsedMs(700) < 200);
    }
    {
        ExecFixture f;
        f.load("STRING abcdefghij\nSTRING more\n", Layout::EN, 10);
        f.exec.start(0);
        for (uint32_t t = 0; t < 25; t++) f.exec.tick(t);
        size_t before = f.sink.presses().size();
        CHECK(before > 0);
        f.sink.block();
        f.exec.tick(25);
        CHECK(f.machine.state() == ExecState::Aborted);
        for (uint32_t t = 26; t < 500; t++) f.exec.tick(t);
        CHECK(f.sink.presses().size() == before);
        CHECK(f.exec.lastError() == ERR_ABORTED);
        CHECK(f.exec.start(600));
        CHECK(!f.sink.blocked());
    }
    {
        ExecFixture f;
        f.load("STRING abc\n", Layout::EN, 10);
        f.exec.start(0);
        f.exec.tick(0);
        f.exec.stop(1);
        CHECK(f.machine.state() == ExecState::Stopped);
        size_t n = f.sink.presses().size();
        for (uint32_t t = 2; t < 200; t++) f.exec.tick(t);
        CHECK(f.sink.presses().size() == n);
    }
    {
        ExecFixture f;
        f.load("ENTER\n");
        f.exec.setOptions(500, true);
        f.exec.start(0);
        f.exec.tick(100);
        CHECK(f.sink.presses().empty());
        f.exec.tick(500);
        CHECK(f.sink.presses().size() == 1);
    }
    {
        ExecFixture f;
        CHECK(!f.exec.start(0));
    }
}

static void testScriptStore() {
    ScriptStore s;
    std::string text = "STRING hello\nENTER\n";
    uint32_t crc = crc32Ieee(reinterpret_cast<const uint8_t*>(text.data()), text.size());
    CHECK(s.begin(0, crc, 0, 10) == ERR_TOO_LARGE);
    CHECK(s.begin(kMaxScriptBytes + 1, crc, 0, 10) == ERR_TOO_LARGE);
    CHECK(s.begin(static_cast<uint32_t>(text.size()), crc, 7, 10) == ERR_INVALID_PARAM);
    CHECK(s.begin(static_cast<uint32_t>(text.size()), crc, 0, 10) == ERR_NONE);
    uint16_t next = 0;
    const uint8_t* d = reinterpret_cast<const uint8_t*>(text.data());
    CHECK(s.chunk(0, d, 5, next) == ERR_NONE && next == 1);
    CHECK(s.chunk(0, d, 5, next) == ERR_NONE && next == 1);
    CHECK(s.chunk(2, d + 5, 5, next) == ERR_OUT_OF_ORDER && next == 1);
    CHECK(s.finish(1) == ERR_INCOMPLETE);
    CHECK(s.chunk(1, d + 5, text.size() - 5, next) == ERR_NONE && next == 2);
    CHECK(s.chunk(2, d, 1, next) == ERR_TOO_LARGE);
    CHECK(s.finish(2) == ERR_NONE);
    CHECK(s.loaded() && s.size() == text.size() && strcmp(s.text(), text.c_str()) == 0);

    ScriptStore bad;
    CHECK(bad.begin(static_cast<uint32_t>(text.size()), crc ^ 1, 0, 10) == ERR_NONE);
    CHECK(bad.chunk(0, d, text.size(), next) == ERR_NONE);
    CHECK(bad.finish(1) == ERR_CHECKSUM_MISMATCH);
    bad.cancel();
    CHECK(bad.chunk(1, d, 1, next) == ERR_BAD_STATE);
}

static void testDebouncer() {
    ButtonDebouncer d(3);
    CHECK(d.update(true, 0) == ButtonDebouncer::Event::None);
    CHECK(d.update(false, 1) == ButtonDebouncer::Event::None);
    CHECK(d.update(true, 2) == ButtonDebouncer::Event::None);
    CHECK(d.update(true, 3) == ButtonDebouncer::Event::None);
    CHECK(d.update(true, 4) == ButtonDebouncer::Event::Pressed);
    CHECK(d.pressed() && d.heldMs(10) == 6);
    CHECK(d.update(true, 5) == ButtonDebouncer::Event::None);
    d.update(false, 6);
    d.update(false, 7);
    CHECK(d.update(false, 8) == ButtonDebouncer::Event::Released);
    CHECK(!d.pressed());
}

static void testConfig() {
    DeviceConfig c;
    setDefaultConfig(c);
    CHECK(strcmp(c.name, "DuckyESP") == 0);
    uint8_t v = 1;
    CHECK(applyConfigItem(c, CFG_LAYOUT, &v, 1) == ERR_NONE && c.layout == 1);
    v = 5;
    CHECK(applyConfigItem(c, CFG_LAYOUT, &v, 1) == ERR_INVALID_PARAM);
    uint8_t big[2] = {0xFF, 0xFF};
    CHECK(applyConfigItem(c, CFG_TYPING_DELAY, big, 2) == ERR_INVALID_PARAM);
    uint8_t ok[2] = {50, 0};
    CHECK(applyConfigItem(c, CFG_TYPING_DELAY, ok, 2) == ERR_NONE && c.typingDelayMs == 50);
    CHECK(applyConfigItem(c, CFG_NAME, reinterpret_cast<const uint8_t*>("My Duck_1"), 9) == ERR_NONE && strcmp(c.name, "My Duck_1") == 0);
    CHECK(applyConfigItem(c, CFG_NAME, reinterpret_cast<const uint8_t*>("bad!"), 4) == ERR_INVALID_PARAM);
    CHECK(applyConfigItem(c, CFG_NAME, reinterpret_cast<const uint8_t*>(""), 0) == ERR_INVALID_PARAM);
    CHECK(applyConfigItem(c, 99, &v, 1) == ERR_INVALID_PARAM);
    FakePlatform p;
    char pin[kPinDigits + 1];
    generatePin(p, pin);
    CHECK(strlen(pin) == kPinDigits);
    for (size_t i = 0; i < kPinDigits; i++) CHECK(pin[i] >= '0' && pin[i] <= '9');
}

struct Session {
    FakeSink sink;
    FakePlatform platform;
    FakeStore store;
    DeviceStateManager dev;
    CommandProtocol proto;
    CaptureResponder out;
    uint8_t seq = 1;
    uint32_t now = 1000;
    std::string pin = "424242";
    Session() : dev(sink, store, platform), proto(dev) {
        Credentials c;
        createCredentials(platform, pin.c_str(), c);
        store.creds = c;
        dev.init();
    }
    void send(uint8_t op, const std::vector<uint8_t>& payload) {
        uint8_t buf[kMaxFrameBytes];
        size_t n = encodeFrame(op, seq++, payload.data(), payload.size(), buf, sizeof(buf));
        proto.onFrame(buf, n, now, out);
    }
    bool authenticate(const std::string& usePin) {
        out.clear();
        send(OP_HELLO, {});
        FrameView h = out.last();
        if (h.opcode != OP_HELLO_RSP) return false;
        uint8_t salt[16];
        uint8_t serverNonce[16];
        memcpy(salt, h.payload + 3, 16);
        memcpy(serverNonce, h.payload + 3 + 16, 16);
        uint8_t key[32];
        deriveKeyFromPin(usePin.c_str(), usePin.size(), salt, key);
        uint8_t clientNonce[16];
        for (int i = 0; i < 16; i++) clientNonce[i] = static_cast<uint8_t>(0xA0 + i);
        uint8_t label = 'C';
        const uint8_t* parts[3] = {&label, serverNonce, clientNonce};
        size_t lens[3] = {1, 16, 16};
        uint8_t mac[32];
        hmacSha256Parts(key, 32, parts, lens, 3, mac);
        std::vector<uint8_t> payload(clientNonce, clientNonce + 16);
        payload.insert(payload.end(), mac, mac + 32);
        out.clear();
        send(OP_AUTH, payload);
        FrameView r = out.view(0);
        if (r.opcode != OP_AUTH_RSP) return false;
        uint8_t proofLabel = 'S';
        const uint8_t* pparts[3] = {&proofLabel, clientNonce, serverNonce};
        uint8_t expected[32];
        hmacSha256Parts(key, 32, pparts, lens, 3, expected);
        return r.payload[0] == 0 && memcmp(r.payload + 1, expected, 32) == 0;
    }
    bool upload(const std::string& text, bool dropAndDuplicate, Layout layout = Layout::EN) {
        uint32_t crc = crc32Ieee(reinterpret_cast<const uint8_t*>(text.data()), text.size());
        std::vector<uint8_t> begin;
        PayloadWriterVec(begin, static_cast<uint32_t>(text.size()), 4);
        PayloadWriterVec(begin, crc, 4);
        begin.push_back(static_cast<uint8_t>(layout));
        PayloadWriterVec(begin, 5, 2);
        PayloadWriterVec(begin, 16, 2);
        out.clear();
        send(OP_SCRIPT_BEGIN, begin);
        if (out.last().opcode != OP_BEGIN_ACK) return false;
        const size_t chunk = 16;
        uint16_t index = 0;
        size_t offset = 0;
        bool dropped = false;
        while (offset < text.size()) {
            size_t n = text.size() - offset < chunk ? text.size() - offset : chunk;
            std::vector<uint8_t> p;
            PayloadWriterVec(p, index, 2);
            p.insert(p.end(), text.begin() + offset, text.begin() + offset + n);
            if (dropAndDuplicate && index == 1 && !dropped) {
                dropped = true;
                index++;
                offset += n;
                continue;
            }
            out.clear();
            send(OP_SCRIPT_CHUNK, p);
            FrameView a = out.last();
            if (a.opcode != OP_CHUNK_ACK) return false;
            uint16_t next = static_cast<uint16_t>(a.payload[0] | (a.payload[1] << 8));
            if (a.payload[2] == ERR_OUT_OF_ORDER) {
                index = next;
                offset = static_cast<size_t>(next) * chunk;
                continue;
            }
            if (dropAndDuplicate && index == 0) {
                out.clear();
                send(OP_SCRIPT_CHUNK, p);
                if (out.last().opcode != OP_CHUNK_ACK) return false;
            }
            index++;
            offset += n;
        }
        std::vector<uint8_t> end;
        PayloadWriterVec(end, index, 2);
        out.clear();
        send(OP_SCRIPT_END, end);
        FrameView r = out.last();
        return r.opcode == OP_END_RSP && r.payload[0] == 0;
    }
    static void PayloadWriterVec(std::vector<uint8_t>& v, uint32_t value, int bytes) {
        for (int i = 0; i < bytes; i++) v.push_back(static_cast<uint8_t>(value >> (8 * i)));
    }
    void runUntilDone(uint32_t maxMs) {
        uint32_t end = now + maxMs;
        while (now < end) {
            proto.tick(now, out);
            now++;
            ExecState s = dev.machine().state();
            if (s != ExecState::Running && s != ExecState::Paused) break;
        }
    }
};

static void testSession() {
    {
        Session s;
        s.out.clear();
        s.send(OP_GET_INFO, {});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_NOT_AUTHENTICATED);
        CHECK(s.authenticate("424242"));
        CHECK(s.dev.authenticated());
        s.out.clear();
        s.send(OP_GET_INFO, {});
        FrameView f = s.out.last();
        CHECK(f.opcode == OP_INFO && f.payload[0] == kFirmwareMajor && f.payload[3] == kProtocolVersion);
        size_t nameOffset = 20;
        CHECK(f.payload[nameOffset] == 8 && memcmp(f.payload + nameOffset + 1, "DuckyESP", 8) == 0);
        size_t modeOffset = nameOffset + 1 + 8;
        CHECK(f.payload[modeOffset] == kOutputModeUsb);
        size_t bleLen = f.payload[modeOffset + 1];
        CHECK(bleLen == strlen(kDefaultBleName) && modeOffset + 2 + bleLen == f.payloadLen);
        CHECK(memcmp(f.payload + modeOffset + 2, kDefaultBleName, bleLen) == 0);
    }
    {
        Session s;
        CHECK(!s.authenticate("000000"));
        CHECK(!s.dev.authenticated());
        s.out.clear();
        s.send(OP_START, {});
        CHECK(s.out.last().payload[0] == ERR_NOT_AUTHENTICATED);
        for (int i = 0; i < 4; i++) s.authenticate("000000");
        s.out.clear();
        s.send(OP_HELLO, {});
        s.out.clear();
        s.send(OP_AUTH, std::vector<uint8_t>(48, 0));
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_LOCKED_OUT);
        s.now += kLockoutMs + 10;
        CHECK(s.authenticate("424242"));
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        std::string script = "STRING Hello DuckyESP\nENTER\nREM done\nSTRINGLN ok\n";
        CHECK(s.upload(script, true));
        CHECK(s.dev.machine().state() == ExecState::Ready);
        s.out.clear();
        s.send(OP_START, {});
        CHECK(s.out.last().opcode == OP_ACK);
        s.runUntilDone(20000);
        CHECK(s.dev.machine().state() == ExecState::Completed);
        std::vector<Report> p = s.sink.presses();
        CHECK(p.size() == 14 + 1 + 2 + 1);
        s.out.clear();
        s.send(OP_GET_STATUS, {});
        FrameView st = s.out.last();
        CHECK(st.opcode == OP_STATUS && st.payload[0] == static_cast<uint8_t>(ExecState::Completed));
        CHECK(st.payload[10] == 0xE8 && st.payload[11] == 0x03);
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        CHECK(!s.upload("STRING ok\nBADCMD\nSTRING \xC3\xBC\n", false));
        FrameView r = s.out.last();
        CHECK(r.opcode == OP_END_RSP && r.payload[0] == ERR_VALIDATION_FAILED);
        CHECK(r.payload[3] == 2 && r.payload[4] == 0);
        CHECK(r.payload[5] == 2);
        CHECK(r.payload[6] == 2 && r.payload[8] == SERR_UNKNOWN_COMMAND);
        CHECK(s.dev.machine().state() == ExecState::Idle);
        s.out.clear();
        s.send(OP_START, {});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_NO_SCRIPT);
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        CHECK(s.upload("STRING a long running script line that takes a while\nSTRING and more\n", false));
        s.out.clear();
        s.send(OP_START, {});
        for (int i = 0; i < 1100; i++) {
            s.proto.tick(s.now++, s.out);
        }
        CHECK(s.dev.machine().state() == ExecState::Running);
        s.out.clear();
        s.send(OP_PAUSE, {});
        CHECK(s.out.last().opcode == OP_ACK);
        CHECK(s.dev.machine().state() == ExecState::Paused);
        size_t n = s.sink.presses().size();
        for (int i = 0; i < 200; i++) s.proto.tick(s.now++, s.out);
        CHECK(s.sink.presses().size() == n);
        s.out.clear();
        s.send(OP_RESUME, {});
        CHECK(s.out.last().opcode == OP_ACK);
        for (int i = 0; i < 30; i++) s.proto.tick(s.now++, s.out);
        s.sink.block();
        s.proto.tick(s.now++, s.out);
        CHECK(s.dev.machine().state() == ExecState::Aborted);
        size_t m = s.sink.presses().size();
        for (int i = 0; i < 300; i++) s.proto.tick(s.now++, s.out);
        CHECK(s.sink.presses().size() == m);
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        CHECK(s.upload("STRING aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\n", false));
        s.out.clear();
        s.send(OP_START, {});
        for (int i = 0; i < 1100; i++) s.proto.tick(s.now++, s.out);
        s.out.clear();
        s.send(OP_ABORT, {});
        CHECK(s.out.last().opcode == OP_ACK);
        CHECK(s.dev.machine().state() == ExecState::Aborted);
        CHECK(s.sink.blocked());
        s.out.clear();
        s.send(OP_START, {});
        CHECK(s.out.last().opcode == OP_ACK);
        CHECK(!s.sink.blocked());
        s.proto.onDisconnected(s.now);
        CHECK(s.dev.machine().state() == ExecState::Stopped);
        CHECK(!s.dev.authenticated());
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        uint8_t buf[kMaxFrameBytes];
        size_t n = encodeFrame(OP_GET_INFO, 1, nullptr, 0, buf, sizeof(buf));
        buf[n - 1] ^= 0xFF;
        s.out.clear();
        s.proto.onFrame(buf, n, s.now, s.out);
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_BAD_CRC);
        s.out.clear();
        s.proto.onFrame(buf, 3, s.now, s.out);
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_MALFORMED);
        s.out.clear();
        s.send(0x55, {});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_UNKNOWN_OPCODE);
        s.out.clear();
        s.send(OP_SCRIPT_CHUNK, {0, 0, 1});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_BAD_STATE);
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        std::vector<uint8_t> cfg = {CFG_LAYOUT, 1, 1, CFG_TYPING_DELAY, 2, 25, 0, CFG_NAME, 4, 'D', 'u', 'c', 'k'};
        s.out.clear();
        s.send(OP_SET_CONFIG, cfg);
        CHECK(s.out.last().opcode == OP_INFO);
        CHECK(s.dev.config().layout == 1 && s.dev.config().typingDelayMs == 25 && strcmp(s.dev.config().name, "Duck") == 0);
        CHECK(s.platform.configChanges == 1 && s.store.hasConfig);
        s.out.clear();
        s.send(OP_SET_CONFIG, {CFG_LAYOUT, 1, 9});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_INVALID_PARAM);
        CHECK(s.dev.config().layout == 1);
        s.out.clear();
        s.send(OP_SET_CONFIG, {CFG_LAYOUT, 5, 1});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_MALFORMED);
    }
}

static void testOutputRouter() {
    FakeSink usb;
    FakeSink ble;
    OutputRouter router(usb, ble);
    uint8_t keys[6] = {4, 0, 0, 0, 0, 0};
    CHECK(router.mode() == kOutputModeUsb);
    CHECK(router.sendReport(0, keys));
    CHECK(usb.reports.size() == 1 && ble.reports.empty());
    router.setMode(kOutputModeBle);
    CHECK(usb.releases == 1 && ble.releases == 1);
    CHECK(router.sendReport(2, keys));
    CHECK(usb.reports.size() == 1 && ble.reports.size() == 1 && ble.reports[0].mods == 2);
    router.setMode(kOutputModeBle);
    CHECK(usb.releases == 1);
    router.block();
    CHECK(router.blocked() && usb.isBlocked && ble.isBlocked);
    CHECK(!router.sendReport(0, keys));
    router.unblock();
    CHECK(!router.blocked());
    router.setMode(77);
    CHECK(router.mode() == kOutputModeUsb);
}

static void testHostsAndModes() {
    {
        DeviceConfig c;
        setDefaultConfig(c);
        CHECK(c.outputMode == kOutputModeUsb && strcmp(c.bleName, kDefaultBleName) == 0);
        uint8_t mode = kOutputModeBle;
        CHECK(applyConfigItem(c, CFG_OUTPUT_MODE, &mode, 1) == ERR_NONE && c.outputMode == kOutputModeBle);
        mode = 2;
        CHECK(applyConfigItem(c, CFG_OUTPUT_MODE, &mode, 1) == ERR_INVALID_PARAM && c.outputMode == kOutputModeBle);
        CHECK(applyConfigItem(c, CFG_OUTPUT_MODE, &mode, 2) == ERR_INVALID_PARAM);
        const char* good = "Conference Room 4";
        CHECK(applyConfigItem(c, CFG_BLE_NAME, reinterpret_cast<const uint8_t*>(good), strlen(good)) == ERR_NONE);
        CHECK(strcmp(c.bleName, good) == 0);
        const char* bad = "bad!name";
        CHECK(applyConfigItem(c, CFG_BLE_NAME, reinterpret_cast<const uint8_t*>(bad), strlen(bad)) == ERR_INVALID_PARAM);
        CHECK(applyConfigItem(c, CFG_BLE_NAME, reinterpret_cast<const uint8_t*>(good), 0) == ERR_INVALID_PARAM);
        std::string longName(kMaxNameLength + 1, 'x');
        CHECK(applyConfigItem(c, CFG_BLE_NAME, reinterpret_cast<const uint8_t*>(longName.c_str()), longName.size()) == ERR_INVALID_PARAM);
        CHECK(strcmp(c.bleName, good) == 0);
    }
    {
        Session s;
        s.out.clear();
        s.send(OP_GET_HOSTS, {});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_NOT_AUTHENTICATED);
        s.out.clear();
        s.send(OP_KICK, {1, 2, 3, 4, 5, 6});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_NOT_AUTHENTICATED);
        CHECK(s.authenticate("424242"));
        s.out.clear();
        s.send(OP_GET_HOSTS, {});
        FrameView f = s.out.last();
        CHECK(f.opcode == OP_HOSTS && f.payloadLen == 2 && f.payload[0] == kOutputModeUsb && f.payload[1] == 0);

        HostInfo a = {{0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0x01}, 65000};
        HostInfo b = {{0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0x02}, 1500};
        s.platform.hosts = {a, b};
        s.out.clear();
        s.send(OP_GET_HOSTS, {});
        f = s.out.last();
        CHECK(f.opcode == OP_HOSTS && f.payloadLen == 2 + 2 * 10 && f.payload[1] == 2);
        CHECK(memcmp(f.payload + 2, a.address, 6) == 0 && f.payload[8] == 65 && f.payload[9] == 0);
        CHECK(memcmp(f.payload + 12, b.address, 6) == 0 && f.payload[18] == 1);

        s.out.clear();
        s.send(OP_KICK, {0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0x01});
        CHECK(s.out.last().opcode == OP_ACK && s.out.last().payload[0] == OP_KICK);
        CHECK(s.platform.hosts.size() == 1);
        s.out.clear();
        s.send(OP_KICK, {0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0x01});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_INVALID_PARAM);
        s.out.clear();
        s.send(OP_KICK, {1, 2, 3});
        CHECK(s.out.last().opcode == OP_ERROR && s.out.last().payload[0] == ERR_MALFORMED);
        s.out.clear();
        s.send(OP_KICK_ALL, {});
        CHECK(s.out.last().opcode == OP_ACK && s.platform.hosts.empty());
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        std::vector<uint8_t> cfg = {CFG_OUTPUT_MODE, 1, kOutputModeBle, CFG_BLE_NAME, 4, 'L', 'a', 'b', '1'};
        s.out.clear();
        s.send(OP_SET_CONFIG, cfg);
        CHECK(s.out.last().opcode == OP_INFO);
        CHECK(s.dev.config().outputMode == kOutputModeBle && strcmp(s.dev.config().bleName, "Lab1") == 0);
        CHECK(s.store.config.outputMode == kOutputModeBle && strcmp(s.store.config.bleName, "Lab1") == 0);
        FrameView f = s.out.last();
        size_t modeOffset = 20 + 1 + 8;
        CHECK(f.payload[modeOffset] == kOutputModeBle && f.payload[modeOffset + 1] == 4);
        CHECK(memcmp(f.payload + modeOffset + 2, "Lab1", 4) == 0);
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        s.out.clear();
        s.send(OP_SET_CONFIG, {CFG_OUTPUT_MODE, 1, kOutputModeBle});
        CHECK(s.upload("STRING a long running script line that takes a while\nSTRING and more\n", false));
        s.platform.usb = true;
        s.out.clear();
        s.send(OP_START, {});
        for (int i = 0; i < 1100; i++) {
            s.proto.tick(s.now++, s.out);
        }
        CHECK(s.dev.machine().state() == ExecState::Running);
        s.platform.usb = false;
        for (int i = 0; i < 20; i++) {
            s.proto.tick(s.now++, s.out);
        }
        CHECK(s.dev.machine().state() == ExecState::Aborted);
    }
    {
        Session s;
        CHECK(s.authenticate("424242"));
        CHECK(s.upload("STRING a long running script line that takes a while\nSTRING and more\n", false));
        s.out.clear();
        s.send(OP_START, {});
        for (int i = 0; i < 1100; i++) {
            s.proto.tick(s.now++, s.out);
        }
        s.platform.usb = false;
        for (int i = 0; i < 20; i++) {
            s.proto.tick(s.now++, s.out);
        }
        CHECK(s.dev.machine().state() == ExecState::Running);
    }
}

int main() {
    testCrc();
    testCrypto();
    testFrames();
    testLayouts();
    testParser();
    testStateMachine();
    testExecutor();
    testScriptStore();
    testDebouncer();
    testConfig();
    testSession();
    testOutputRouter();
    testHostsAndModes();
    printf("%d checks, %d failures\n", g_checks, g_failures);
    return g_failures == 0 ? 0 : 1;
}
