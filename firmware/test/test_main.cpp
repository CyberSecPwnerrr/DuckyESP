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
#include "../DuckyESP/ScriptExpression.h"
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
    CHECK(layoutFromId(5, l) && l == Layout::IT);
    CHECK(!layoutFromId(6, l));
    CHECK(key(Layout::GB, '#').usage == 0x32 && key(Layout::GB, '#').modifiers == 0);
    CHECK(key(Layout::GB, '"').usage == 0x1F && key(Layout::GB, '"').modifiers == 0x02);
    CHECK(key(Layout::GB, 0x00A3).usage == 0x20);
    CHECK(key(Layout::FR, 'a').usage == 0x14);
    CHECK(key(Layout::FR, 'm').usage == 0x33);
    CHECK(key(Layout::FR, '1').usage == 0x1E && key(Layout::FR, '1').modifiers == 0x02);
    CHECK(key(Layout::FR, '@').usage == 0x27 && key(Layout::FR, '@').modifiers == 0x40);
    CHECK(key(Layout::FR, '^').dead);
    CHECK(key(Layout::ES, '@').usage == 0x1F && key(Layout::ES, '@').modifiers == 0x40);
    CHECK(key(Layout::ES, 0x00F1).usage == 0x33);
    CHECK(key(Layout::IT, '@').usage == 0x33 && key(Layout::IT, '@').modifiers == 0x40);
    CHECK(key(Layout::IT, 0x20AC).usage == 0x22);
    CHECK(!lookupKey(Layout::GB, 0x00FC, ks));
}

static bool parse(const char* line, Layout l, bool rep, Command& c, ParseError& e) {
    return parseLine(line, strlen(line), l, rep, c, e);
}

static void testParser() {
    Command c;
    ParseError e;
    CHECK(parse("CTRL ALT DELETE", Layout::EN, false, c, e) && c.type == CommandType::Key &&
          c.modifiers == (kModLeftCtrl | kModLeftAlt) && c.usage == 0x4C && c.hasKey);
    CHECK(parse("CTRL SHIFT ESC", Layout::EN, false, c, e) && c.modifiers == (kModLeftCtrl | kModLeftShift) && c.usage == 0x29);
    CHECK(parse("GUI SHIFT s", Layout::EN, false, c, e) && c.modifiers == (kModLeftGui | kModLeftShift) && c.usage == 0x16);
    CHECK(parse("CTRL-ALT t", Layout::EN, false, c, e) && c.modifiers == (kModLeftCtrl | kModLeftAlt) && c.usage == 0x17);
    CHECK(parse("ALT", Layout::EN, false, c, e) && c.modifiers == kModLeftAlt && !c.hasKey);
    CHECK(!parse("CTRL CTRL c", Layout::EN, false, c, e) && e.code == SERR_INVALID_KEY_COMBINATION);
    CHECK(parse("HOLD SHIFT", Layout::EN, false, c, e) && c.type == CommandType::Hold && c.modifiers == kModLeftShift && !c.hasKey);
    CHECK(parse("HOLD a", Layout::EN, false, c, e) && c.type == CommandType::Hold && c.usage == 0x04);
    CHECK(!parse("HOLD", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(parse("RELEASE a", Layout::EN, false, c, e) && c.type == CommandType::Release && c.usage == 0x04);
    CHECK(parse("RELEASE", Layout::EN, false, c, e) && c.type == CommandType::ReleaseAll);
    CHECK(parse("REM_BLOCK", Layout::EN, false, c, e) && c.type == CommandType::Nop);
    CHECK(isBlockCommentStart("  REM_BLOCK ", 11) && !isBlockCommentStart("REM_BLOCK x", 11));
    CHECK(isBlockCommentEnd("END_REM", 7));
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
        f.load("REM_BLOCK\nSTRING nope\nBOGUS\nEND_REM\nSTRING a\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        std::vector<Report> p = f.sink.presses();
        CHECK(p.size() == 1 && p[0].key == 0x04);
    }
    {
        ExecFixture f;
        f.load("HOLD SHIFT\nSTRING a\nRELEASE SHIFT\nSTRING b\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        std::vector<Report> p = f.sink.presses();
        bool upperA = false;
        bool lowerB = false;
        for (const Report& r : p) {
            upperA = upperA || (r.key == 0x04 && (r.mods & kModLeftShift) != 0);
            lowerB = lowerB || (r.key == 0x05 && r.mods == 0);
        }
        CHECK(upperA && lowerB);
        CHECK(f.sink.releases > 0);
    }
    {
        ExecFixture f;
        f.load("CTRL ALT DELETE\n");
        f.runAll();
        std::vector<Report> p = f.sink.presses();
        CHECK(p.size() == 1 && p[0].mods == (kModLeftCtrl | kModLeftAlt) && p[0].key == 0x4C);
    }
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

static bool evalText(const char* text, const VariableTable* vars, bool runtime, int32_t& out, uint8_t& code) {
    ExprError e;
    bool ok = evaluateExpression(text, strlen(text), vars, runtime, out, e);
    code = ok ? 0 : e.code;
    return ok;
}

static void testExpressions() {
    int32_t v = 0;
    uint8_t code = 0;
    CHECK(evalText("1 + 2 * 3", nullptr, true, v, code) && v == 7);
    CHECK(evalText("(1 + 2) * 3", nullptr, true, v, code) && v == 9);
    CHECK(evalText("10 / 3", nullptr, true, v, code) && v == 3);
    CHECK(evalText("10 % 3", nullptr, true, v, code) && v == 1);
    CHECK(evalText("-5 + 2", nullptr, true, v, code) && v == -3);
    CHECK(evalText("5 - -2", nullptr, true, v, code) && v == 7);
    CHECK(evalText("3 > 2", nullptr, true, v, code) && v == 1);
    CHECK(evalText("3 <= 2", nullptr, true, v, code) && v == 0);
    CHECK(evalText("2 == 2 && 3 != 4", nullptr, true, v, code) && v == 1);
    CHECK(evalText("0 || 0", nullptr, true, v, code) && v == 0);
    CHECK(evalText("!0", nullptr, true, v, code) && v == 1);
    CHECK(evalText("!5", nullptr, true, v, code) && v == 0);
    CHECK(evalText("TRUE && !FALSE", nullptr, true, v, code) && v == 1);
    CHECK(evalText("  7  ", nullptr, true, v, code) && v == 7);
    CHECK(evalText("2147483647", nullptr, true, v, code) && v == 2147483647);
    CHECK(!evalText("2147483648", nullptr, true, v, code) && code == SERR_VALUE_OUT_OF_RANGE);
    CHECK(!evalText("2147483647 + 1", nullptr, true, v, code) && code == SERR_VALUE_OUT_OF_RANGE);
    CHECK(evalText("2147483647 + 1", nullptr, false, v, code));
    CHECK(!evalText("1 / 0", nullptr, true, v, code) && code == SERR_DIVISION_BY_ZERO);
    CHECK(!evalText("1 % 0", nullptr, true, v, code) && code == SERR_DIVISION_BY_ZERO);
    CHECK(evalText("1 / 0", nullptr, false, v, code));
    CHECK(evalText("0 && 1 / 0", nullptr, true, v, code) && v == 0);
    CHECK(evalText("1 || 1 / 0", nullptr, true, v, code) && v == 1);
    CHECK(!evalText("", nullptr, true, v, code) && code == SERR_MISSING_ARGUMENT);
    CHECK(!evalText("   ", nullptr, true, v, code) && code == SERR_MISSING_ARGUMENT);
    CHECK(!evalText("1 +", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("(1", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("1)", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("1 = 1", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("5abc", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("foo", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("$", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("$1a", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("$aaaaaaaaaaaaaaaaaaaa", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(!evalText("((((((((1))))))))", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(evalText("((((((1))))))", nullptr, true, v, code) && v == 1);
    CHECK(!evalText("!!!!!!!!!!!!!!!!!!!!1", nullptr, true, v, code) && code == SERR_INVALID_EXPRESSION);
    CHECK(evalText("$anything + 1", nullptr, false, v, code));

    VariableTable vars;
    int a = vars.declare("a", 1);
    int b = vars.declare("count_2", 7);
    CHECK(a == 0 && b == 1 && vars.count() == 2);
    CHECK(vars.declare("a", 1) == 0 && vars.count() == 2);
    CHECK(vars.find("count_2", 7) == 1 && vars.find("count", 5) == -1 && vars.find("c", 1) == -1);
    CHECK(vars.declare("", 0) == -1);
    CHECK(vars.declare("aaaaaaaaaaaaaaaaa", 17) == -1);
    vars.set(a, 4);
    vars.set(b, 10);
    CHECK(evalText("$a * $count_2", &vars, true, v, code) && v == 40);
    CHECK(!evalText("$missing", &vars, true, v, code) && code == SERR_UNDEFINED_VARIABLE);
    CHECK(evalText("$a<5&&$count_2>=10", &vars, true, v, code) && v == 1);
    vars.resetValues();
    CHECK(vars.get(a) == 0 && vars.get(b) == 0 && vars.count() == 2);
    char name[2] = {0, 0};
    VariableTable full;
    int declared = 0;
    for (int i = 0; i < 20; i++) {
        name[0] = static_cast<char>('a' + i);
        if (full.declare(name, 1) >= 0) {
            declared++;
        }
    }
    CHECK(declared == static_cast<int>(kMaxVariables));
    CHECK(scanVariableName("abc_1 x", 7) == 5 && scanVariableName("1a", 2) == 0 && scanVariableName("_", 1) == 1);
}

static void testControlParsing() {
    Command c;
    ParseError e;
    CHECK(parse("VAR $i = 0", Layout::EN, false, c, e) && c.type == CommandType::Var && c.nameLen == 1 && c.name[0] == 'i');
    CHECK(parse("VAR $count=1+2", Layout::EN, false, c, e) && c.type == CommandType::Var && c.nameLen == 5 && c.exprLen == 3);
    CHECK(!parse("VAR", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(!parse("VAR i = 1", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(!parse("VAR $i", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(!parse("VAR $i ==", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(!parse("VAR $i =", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(!parse("VAR $i = 1 +", Layout::EN, false, c, e) && e.code == SERR_INVALID_EXPRESSION);
    CHECK(parse("$i = $i + 1", Layout::EN, false, c, e) && c.type == CommandType::Assign && c.nameLen == 1);
    CHECK(parse("$i=5", Layout::EN, false, c, e) && c.type == CommandType::Assign);
    CHECK(!parse("$i == 5", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(!parse("$", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(parse("IF ($a > 1) THEN", Layout::EN, false, c, e) && c.type == CommandType::If && c.exprLen == 8);
    CHECK(parse("IF $a > 1 THEN", Layout::EN, false, c, e) && c.type == CommandType::If);
    CHECK(parse("IF ($a>1)THEN", Layout::EN, false, c, e) && c.type == CommandType::If);
    CHECK(!parse("IF ($a > 1)", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(!parse("IF $aTHEN", Layout::EN, false, c, e) && e.code == SERR_INVALID_ARGUMENT);
    CHECK(!parse("IF", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(!parse("IF THEN", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(parse("ELSE IF 1 == 1 THEN", Layout::EN, false, c, e) && c.type == CommandType::ElseIf);
    CHECK(parse("ELSE", Layout::EN, false, c, e) && c.type == CommandType::Else);
    CHECK(!parse("ELSE now", Layout::EN, false, c, e) && e.code == SERR_UNEXPECTED_ARGUMENT);
    CHECK(!parse("ELSE IF THEN", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(parse("END_IF", Layout::EN, false, c, e) && c.type == CommandType::EndIf);
    CHECK(parse("END_WHILE", Layout::EN, false, c, e) && c.type == CommandType::EndWhile);
    CHECK(!parse("END_IF now", Layout::EN, false, c, e) && e.code == SERR_UNEXPECTED_ARGUMENT);
    CHECK(parse("WHILE ($i < 3)", Layout::EN, false, c, e) && c.type == CommandType::While);
    CHECK(parse("WHILE TRUE", Layout::EN, false, c, e) && c.type == CommandType::While);
    CHECK(!parse("WHILE", Layout::EN, false, c, e) && e.code == SERR_MISSING_ARGUMENT);
    CHECK(parse("DELAY $ms", Layout::EN, false, c, e) && c.type == CommandType::Delay && c.exprLen == 3);
    CHECK(parse("DELAY (5 + 5)", Layout::EN, false, c, e) && c.exprLen == 7);
    CHECK(!parse("DELAY $", Layout::EN, false, c, e) && e.code == SERR_INVALID_EXPRESSION);
    CHECK(parse("REPEAT $n", Layout::EN, true, c, e) && c.type == CommandType::Repeat && c.exprLen == 2);
    CHECK(!parse("REPEAT $n", Layout::EN, false, c, e) && e.code == SERR_REPEAT_WITHOUT_TARGET);

    VariableTable vars;
    vars.declare("x", 1);
    const char* ifLine = "IF $x > 0 THEN";
    CHECK(parseLine(ifLine, strlen(ifLine), Layout::EN, false, c, e, &vars));
    const char* bad = "IF $y > 0 THEN";
    CHECK(!parseLine(bad, strlen(bad), Layout::EN, false, c, e, &vars) && e.code == SERR_UNDEFINED_VARIABLE);
    const char* assign = "$y = 1";
    CHECK(!parseLine(assign, strlen(assign), Layout::EN, false, c, e, &vars) && e.code == SERR_UNDEFINED_VARIABLE);
    const char* decl = "VAR $y = $x + 1";
    CHECK(parseLine(decl, strlen(decl), Layout::EN, false, c, e, &vars));
    const char* selfRef = "VAR $z = $z + 1";
    CHECK(!parseLine(selfRef, strlen(selfRef), Layout::EN, false, c, e, &vars) && e.code == SERR_UNDEFINED_VARIABLE);

    CHECK(classifyControl("  IF x THEN", 11) == ControlKind::If);
    CHECK(classifyControl("ELSE IF x THEN", 14) == ControlKind::ElseIf);
    CHECK(classifyControl("ELSE", 4) == ControlKind::Else);
    CHECK(classifyControl("ELSEIF", 6) == ControlKind::None);
    CHECK(classifyControl("END_IF", 6) == ControlKind::EndIf);
    CHECK(classifyControl("END_WHILE", 9) == ControlKind::EndWhile);
    CHECK(classifyControl("WHILE 1", 7) == ControlKind::While);
    CHECK(classifyControl("STRING IF", 9) == ControlKind::None);
    CHECK(classifyControl("", 0) == ControlKind::None);

    const char* name = nullptr;
    const char* expr = nullptr;
    size_t nameLen = 0;
    size_t exprLen = 0;
    CHECK(parseVarHeader("  VAR $abc = 4 + 1", 18, name, nameLen, expr, exprLen) && nameLen == 3 && exprLen == 5);
    CHECK(!parseVarHeader("VAR $abc", 8, name, nameLen, expr, exprLen));
    CHECK(!parseVarHeader("VARX $a = 1", 11, name, nameLen, expr, exprLen));
    CHECK(!parseVarHeader("STRING VAR $a = 1", 17, name, nameLen, expr, exprLen));

    VariableTable collected;
    const char* script = "VAR $a = 1\nREM_BLOCK\nVAR $hidden = 1\nEND_REM\nVAR $b = 2\n$a = 3\n";
    collectVariables(script, strlen(script), collected);
    CHECK(collected.count() == 2 && collected.find("a", 1) == 0 && collected.find("b", 1) == 1 && collected.find("hidden", 6) < 0);
}

static ValidationReport validateText(const char* text) {
    ValidationReport rep;
    validateScript(text, strlen(text), Layout::EN, rep);
    return rep;
}

static void testControlValidation() {
    ValidationReport r = validateText("VAR $i = 0\nWHILE $i < 3\n  STRING a\n  $i = $i + 1\nEND_WHILE\n");
    CHECK(r.errorCount == 0 && r.lineCount == 5);
    r = validateText("VAR $i = 1\nIF $i == 1 THEN\nSTRING a\nELSE IF $i == 2 THEN\nSTRING b\nELSE\nSTRING c\nEND_IF\n");
    CHECK(r.errorCount == 0);
    r = validateText("IF 1 THEN\nWHILE 0\nIF 1 THEN\nSTRING a\nEND_IF\nEND_WHILE\nEND_IF\n");
    CHECK(r.errorCount == 0);
    r = validateText("END_IF\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 1 && r.issues[0].code == SERR_UNMATCHED_BLOCK);
    r = validateText("IF 1 THEN\nSTRING a\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 1 && r.issues[0].code == SERR_UNMATCHED_BLOCK);
    r = validateText("WHILE 1\nIF 1 THEN\nEND_WHILE\n");
    CHECK(r.errorCount >= 1 && r.issues[0].line == 3 && r.issues[0].code == SERR_UNMATCHED_BLOCK);
    r = validateText("IF 1 THEN\nELSE\nELSE\nEND_IF\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 3 && r.issues[0].code == SERR_UNMATCHED_BLOCK);
    r = validateText("IF 1 THEN\nELSE\nELSE IF 1 THEN\nEND_IF\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 3 && r.issues[0].code == SERR_UNMATCHED_BLOCK);
    r = validateText("ELSE\n");
    CHECK(r.errorCount == 1 && r.issues[0].code == SERR_UNMATCHED_BLOCK);
    r = validateText("WHILE 1\nEND_IF\nEND_WHILE\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 2 && r.issues[0].code == SERR_UNMATCHED_BLOCK);
    r = validateText("STRING a\nREPEAT 2\nIF 1 THEN\nREPEAT 2\nEND_IF\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 4 && r.issues[0].code == SERR_REPEAT_WITHOUT_TARGET);
    r = validateText("IF 1 THEN\nEND_IF\nREPEAT 2\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 3 && r.issues[0].code == SERR_REPEAT_WITHOUT_TARGET);
    r = validateText("VAR $a = 1\nREPEAT 2\n");
    CHECK(r.errorCount == 1 && r.issues[0].code == SERR_REPEAT_WITHOUT_TARGET);
    r = validateText("IF $nope == 1 THEN\nEND_IF\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 1 && r.issues[0].code == SERR_UNDEFINED_VARIABLE);
    r = validateText("VAR $a = $a + 1\n$a = 2\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 1 && r.issues[0].code == SERR_UNDEFINED_VARIABLE);
    r = validateText("IF 1 THEN\nSTRING a\n");
    CHECK(r.errorCount == 1);
    r = validateText("REM_BLOCK\nIF 1 THEN\nEND_REM\nSTRING a\n");
    CHECK(r.errorCount == 0);
    r = validateText("IF 1 THEN\nSTRING a\nEND_IF\nEND_IF\n");
    CHECK(r.errorCount == 1 && r.issues[0].line == 4);

    std::string deep;
    for (size_t i = 0; i < kMaxBlockDepth + 1; i++) {
        deep += "IF 1 THEN\n";
    }
    for (size_t i = 0; i < kMaxBlockDepth + 1; i++) {
        deep += "END_IF\n";
    }
    r = validateText(deep.c_str());
    CHECK(r.errorCount == 1 && r.issues[0].code == SERR_BLOCK_TOO_DEEP && r.issues[0].line == kMaxBlockDepth + 1);
    std::string ok;
    for (size_t i = 0; i < kMaxBlockDepth; i++) {
        ok += "IF 1 THEN\n";
    }
    for (size_t i = 0; i < kMaxBlockDepth; i++) {
        ok += "END_IF\n";
    }
    r = validateText(ok.c_str());
    CHECK(r.errorCount == 0);

    std::string many;
    for (size_t i = 0; i < kMaxVariables + 1; i++) {
        many += "VAR $v" + std::to_string(i) + " = 0\n";
    }
    r = validateText(many.c_str());
    CHECK(r.errorCount == 1 && r.issues[0].code == SERR_TOO_MANY_VARIABLES && r.issues[0].line == kMaxVariables + 1);
    std::string exact;
    for (size_t i = 0; i < kMaxVariables; i++) {
        exact += "VAR $v" + std::to_string(i) + " = 0\n";
    }
    r = validateText(exact.c_str());
    CHECK(r.errorCount == 0);
}

static std::vector<uint8_t> typedKeys(ExecFixture& f) {
    std::vector<uint8_t> keys;
    for (const Report& r : f.sink.presses()) {
        keys.push_back(r.key);
    }
    return keys;
}

static void testControlExecution() {
    {
        ExecFixture f;
        f.load("VAR $i = 0\nWHILE $i < 3\nSTRING a\n$i = $i + 1\nEND_WHILE\nSTRING b\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x04, 0x04, 0x04, 0x05}));
    }
    {
        ExecFixture f;
        f.load("VAR $i = 5\nWHILE $i < 3\nSTRING a\nEND_WHILE\nSTRING b\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x05}));
    }
    {
        ExecFixture f;
        f.load("VAR $x = 1\nIF $x == 1 THEN\nSTRING a\nELSE IF $x == 2 THEN\nSTRING b\nELSE\nSTRING c\nEND_IF\nSTRING d\n");
        f.runAll();
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x04, 0x07}));
    }
    {
        ExecFixture f;
        f.load("VAR $x = 2\nIF $x == 1 THEN\nSTRING a\nELSE IF $x == 2 THEN\nSTRING b\nELSE\nSTRING c\nEND_IF\nSTRING d\n");
        f.runAll();
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x05, 0x07}));
    }
    {
        ExecFixture f;
        f.load("VAR $x = 3\nIF $x == 1 THEN\nSTRING a\nELSE IF $x == 2 THEN\nSTRING b\nELSE\nSTRING c\nEND_IF\nSTRING d\n");
        f.runAll();
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x06, 0x07}));
    }
    {
        ExecFixture f;
        f.load("VAR $x = 3\nIF $x == 1 THEN\nSTRING a\nELSE IF $x == 2 THEN\nSTRING b\nEND_IF\nSTRING d\n");
        f.runAll();
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x07}));
    }
    {
        ExecFixture f;
        f.load("IF 0 THEN\nIF 1 THEN\nSTRING a\nEND_IF\nWHILE 1\nSTRING b\nEND_WHILE\nELSE\nSTRING c\nEND_IF\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x06}));
    }
    {
        ExecFixture f;
        f.load("VAR $i = 0\nWHILE $i < 4\nIF $i % 2 == 0 THEN\nSTRING e\nELSE\nSTRING o\nEND_IF\n$i = $i + 1\nEND_WHILE\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x08, 0x12, 0x08, 0x12}));
    }
    {
        ExecFixture f;
        f.load("VAR $i = 0\nWHILE $i < 2\nVAR $j = 0\nWHILE $j < 2\nSTRING x\n$j = $j + 1\nEND_WHILE\n$i = $i + 1\nEND_WHILE\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK(typedKeys(f).size() == 4);
    }
    {
        ExecFixture f;
        f.load("VAR $n = 3\nSTRING a\nREPEAT $n\nSTRING b\n");
        f.runAll();
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x04, 0x04, 0x04, 0x04, 0x05}));
    }
    {
        ExecFixture f;
        f.load("VAR $i = 0\nWHILE $i < 2\nSTRING a\nREPEAT 2\n$i = $i + 1\nEND_WHILE\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK(typedKeys(f).size() == 6);
    }
    {
        ExecFixture f;
        f.load("VAR $ms = 40\nDELAY $ms\nSTRING a\n");
        uint32_t end = f.runAll();
        CHECK(f.machine.state() == ExecState::Completed && end >= 40);
        CHECK(typedKeys(f).size() == 1);
    }
    {
        ExecFixture f;
        f.load("VAR $ms = 0\nDELAY $ms\nSTRING a\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Error);
        CHECK(f.sink.presses().empty());
    }
    {
        ExecFixture f;
        f.load("VAR $n = 5000\nSTRING a\nREPEAT $n\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Error);
    }
    {
        ExecFixture f;
        f.load("VAR $z = 0\nVAR $r = 10 / $z\nSTRING a\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Error);
        CHECK(f.sink.presses().empty());
    }
    {
        ExecFixture f;
        f.load("VAR $z = 0\nIF $z != 0 && 10 / $z > 1 THEN\nSTRING a\nELSE\nSTRING b\nEND_IF\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK((typedKeys(f) == std::vector<uint8_t>{0x05}));
    }
    {
        ExecFixture f;
        f.load("VAR $a = 1\nIF $a == 1 THEN\nVAR $late = 7\nEND_IF\nIF $late == 7 THEN\nSTRING a\nEND_IF\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK(typedKeys(f).size() == 1);
    }
    {
        ExecFixture f;
        f.load("IF 0 THEN\nVAR $late = 7\nEND_IF\nIF $late == 0 THEN\nSTRING a\nEND_IF\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK(typedKeys(f).size() == 1);
    }
    {
        ExecFixture f;
        f.load("END_IF\nSTRING a\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Error);
    }
    {
        ExecFixture f;
        f.load("IF 0 THEN\nSTRING a\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Error);
    }
    {
        ExecFixture f;
        f.load("VAR $i = 0\nWHILE $i < 3\n$i = $i + 1\nEND_WHILE\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        CHECK(f.exec.progressPermille() == 1000);
    }
    {
        ExecFixture f;
        f.load("WHILE TRUE\nEND_WHILE\n");
        f.exec.start(0);
        uint32_t now = 0;
        for (int i = 0; i < 2000; i++) {
            f.exec.tick(now++);
        }
        CHECK(f.machine.state() == ExecState::Running);
        CHECK(f.exec.pause(now) && f.machine.state() == ExecState::Paused);
        CHECK(f.exec.resume(now) && f.machine.state() == ExecState::Running);
        f.exec.abort(now);
        CHECK(f.machine.state() == ExecState::Aborted);
    }
    {
        ExecFixture f;
        f.load("VAR $i = 0\nWHILE $i < 100000\n$i = $i + 1\nEND_WHILE\nSTRING a\n");
        f.exec.start(0);
        uint32_t now = 0;
        int ticks = 0;
        while (f.machine.state() == ExecState::Running && ticks < 100) {
            f.exec.tick(now++);
            ticks++;
        }
        CHECK(f.machine.state() == ExecState::Running);
        f.exec.stop(now);
        CHECK(f.machine.state() == ExecState::Stopped);
    }
    {
        ExecFixture f;
        f.load("VAR $i = 0\nWHILE $i < 2\n$i = $i + 1\nEND_WHILE\nSTRING a\n");
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed);
        size_t first = f.sink.presses().size();
        f.machine.apply(ExecEvent::Reset);
        f.machine.apply(ExecEvent::BeginTransfer);
        f.machine.apply(ExecEvent::TransferComplete);
        f.runAll();
        CHECK(f.machine.state() == ExecState::Completed && f.sink.presses().size() == first * 2);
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
    CHECK(applyConfigItem(c, CFG_LAYOUT, &v, 1) == ERR_NONE && c.layout == 5);
    v = 6;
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
    testExpressions();
    testControlParsing();
    testControlValidation();
    testControlExecution();
    testScriptStore();
    testDebouncer();
    testConfig();
    testSession();
    testOutputRouter();
    testHostsAndModes();
    printf("%d checks, %d failures\n", g_checks, g_failures);
    return g_failures == 0 ? 0 : 1;
}
