#include "ScriptParser.h"

#include <string.h>

#include "Utf8.h"

namespace duckyesp {

namespace {

struct NamedKey {
    const char* name;
    uint8_t usage;
};

const NamedKey kNamedKeys[] = {
    {"ENTER", 0x28}, {"ESC", 0x29}, {"ESCAPE", 0x29}, {"BACKSPACE", 0x2A}, {"TAB", 0x2B},
    {"SPACE", 0x2C}, {"CAPSLOCK", 0x39}, {"F1", 0x3A}, {"F2", 0x3B}, {"F3", 0x3C},
    {"F4", 0x3D}, {"F5", 0x3E}, {"F6", 0x3F}, {"F7", 0x40}, {"F8", 0x41},
    {"F9", 0x42}, {"F10", 0x43}, {"F11", 0x44}, {"F12", 0x45}, {"INSERT", 0x49},
    {"HOME", 0x4A}, {"PAGEUP", 0x4B}, {"DELETE", 0x4C}, {"DEL", 0x4C}, {"END", 0x4D},
    {"PAGEDOWN", 0x4E}, {"RIGHT", 0x4F}, {"LEFT", 0x50}, {"DOWN", 0x51}, {"UP", 0x52},
    {"MENU", 0x65}, {"APP", 0x65}};

struct ModifierName {
    const char* name;
    uint8_t bit;
};

const ModifierName kModifiers[] = {
    {"CTRL", kModLeftCtrl}, {"CONTROL", kModLeftCtrl}, {"SHIFT", kModLeftShift},
    {"ALT", kModLeftAlt}, {"GUI", kModLeftGui}, {"WINDOWS", kModLeftGui}};

bool equalsToken(const char* token, size_t len, const char* name) {
    return strlen(name) == len && memcmp(token, name, len) == 0;
}

bool findNamedKey(const char* token, size_t len, uint8_t& usage) {
    for (const NamedKey& k : kNamedKeys) {
        if (equalsToken(token, len, k.name)) {
            usage = k.usage;
            return true;
        }
    }
    return false;
}

bool findModifier(const char* token, size_t len, uint8_t& bit) {
    for (const ModifierName& m : kModifiers) {
        if (equalsToken(token, len, m.name)) {
            bit = m.bit;
            return true;
        }
    }
    return false;
}

bool isBlank(char c) {
    return c == ' ' || c == '\t';
}

void trim(const char*& s, size_t& len) {
    while (len > 0 && isBlank(s[0])) {
        s++;
        len--;
    }
    while (len > 0 && isBlank(s[len - 1])) {
        len--;
    }
}

bool fail(ParseError& err, uint8_t code, size_t column) {
    err.code = code;
    err.column = static_cast<uint16_t>(column > 65535 ? 65535 : column);
    return false;
}

bool parseNumber(const char* s, size_t len, uint32_t minValue, uint32_t maxValue, size_t column, uint32_t& out, ParseError& err) {
    if (len == 0) {
        return fail(err, SERR_MISSING_ARGUMENT, column);
    }
    uint64_t value = 0;
    for (size_t i = 0; i < len; i++) {
        if (s[i] < '0' || s[i] > '9') {
            return fail(err, SERR_INVALID_ARGUMENT, column + i);
        }
        value = value * 10 + static_cast<uint64_t>(s[i] - '0');
        if (value > 0xFFFFFFFFull) {
            return fail(err, SERR_VALUE_OUT_OF_RANGE, column);
        }
    }
    if (value < minValue || value > maxValue) {
        return fail(err, SERR_VALUE_OUT_OF_RANGE, column);
    }
    out = static_cast<uint32_t>(value);
    return true;
}

bool checkText(const char* s, size_t len, Layout layout, size_t baseColumn, ParseError& err) {
    size_t i = 0;
    while (i < len) {
        uint32_t cp = 0;
        size_t used = decodeUtf8(s + i, len - i, cp);
        if (used == 0) {
            return fail(err, SERR_INVALID_ENCODING, baseColumn + i);
        }
        KeyStroke ks;
        if (!lookupKey(layout, cp, ks)) {
            return fail(err, SERR_UNMAPPABLE_CHARACTER, baseColumn + i);
        }
        i += used;
    }
    return true;
}

bool parseModifierWord(const char* word, size_t wordLen, uint8_t& mods) {
    mods = 0;
    size_t start = 0;
    bool any = false;
    while (start <= wordLen) {
        size_t end = start;
        while (end < wordLen && word[end] != '-') {
            end++;
        }
        uint8_t bit = 0;
        if (end == start || !findModifier(word + start, end - start, bit)) {
            return false;
        }
        if (mods & bit) {
            return false;
        }
        mods |= bit;
        any = true;
        if (end == wordLen) {
            break;
        }
        start = end + 1;
    }
    return any;
}

}

bool nextScriptLine(const char* text, size_t len, size_t& pos, const char*& line, size_t& lineLen) {
    if (pos >= len) {
        return false;
    }
    size_t end = pos;
    while (end < len && text[end] != '\n') {
        end++;
    }
    line = text + pos;
    lineLen = end - pos;
    if (lineLen > 0 && line[lineLen - 1] == '\r') {
        lineLen--;
    }
    pos = end + 1;
    return true;
}

size_t countScriptLines(const char* text, size_t len) {
    size_t pos = 0;
    size_t count = 0;
    const char* line = nullptr;
    size_t lineLen = 0;
    while (nextScriptLine(text, len, pos, line, lineLen)) {
        count++;
    }
    return count;
}

bool parseLine(const char* line, size_t len, Layout layout, bool repeatAllowed, Command& cmd, ParseError& err) {
    cmd.type = CommandType::Nop;
    cmd.value = 0;
    cmd.modifiers = 0;
    cmd.usage = 0;
    cmd.hasKey = false;
    cmd.text = nullptr;
    cmd.textLen = 0;
    if (len > kMaxLineBytes) {
        return fail(err, SERR_LINE_TOO_LONG, 1);
    }
    size_t i = 0;
    while (i < len && isBlank(line[i])) {
        i++;
    }
    if (i == len) {
        return true;
    }
    size_t wordStart = i;
    while (i < len && !isBlank(line[i])) {
        i++;
    }
    const char* word = line + wordStart;
    size_t wordLen = i - wordStart;
    bool hasSeparator = i < len;
    const char* rest = line + (hasSeparator ? i + 1 : len);
    size_t restLen = hasSeparator ? len - i - 1 : 0;
    size_t restColumn = (hasSeparator ? i + 2 : len + 1);

    if (equalsToken(word, wordLen, "REM")) {
        return true;
    }
    if (equalsToken(word, wordLen, "STRING") || equalsToken(word, wordLen, "STRINGLN")) {
        bool newline = wordLen == 8;
        if (!newline && restLen == 0) {
            return fail(err, SERR_MISSING_ARGUMENT, restColumn);
        }
        if (!checkText(rest, restLen, layout, restColumn, err)) {
            return false;
        }
        cmd.type = newline ? CommandType::TextLine : CommandType::Text;
        cmd.text = rest;
        cmd.textLen = restLen;
        return true;
    }

    const char* arg = rest;
    size_t argLen = restLen;
    trim(arg, argLen);

    if (equalsToken(word, wordLen, "DELAY")) {
        uint32_t value = 0;
        if (!parseNumber(arg, argLen, kMinDelayMs, kMaxDelayMs, restColumn, value, err)) {
            return false;
        }
        cmd.type = CommandType::Delay;
        cmd.value = value;
        return true;
    }
    if (equalsToken(word, wordLen, "REPEAT")) {
        uint32_t value = 0;
        if (!repeatAllowed) {
            return fail(err, SERR_REPEAT_WITHOUT_TARGET, 1);
        }
        if (!parseNumber(arg, argLen, 1, kMaxRepeat, restColumn, value, err)) {
            return false;
        }
        cmd.type = CommandType::Repeat;
        cmd.value = value;
        return true;
    }

    uint8_t usage = 0;
    if (findNamedKey(word, wordLen, usage)) {
        if (argLen != 0) {
            return fail(err, SERR_UNEXPECTED_ARGUMENT, restColumn);
        }
        cmd.type = CommandType::Key;
        cmd.usage = usage;
        cmd.hasKey = true;
        return true;
    }

    uint8_t mods = 0;
    if (parseModifierWord(word, wordLen, mods)) {
        cmd.type = CommandType::Key;
        cmd.modifiers = mods;
        if (argLen == 0) {
            return true;
        }
        uint8_t namedUsage = 0;
        if (findNamedKey(arg, argLen, namedUsage)) {
            cmd.usage = namedUsage;
            cmd.hasKey = true;
            return true;
        }
        uint32_t cp = 0;
        size_t used = decodeUtf8(arg, argLen, cp);
        if (used == 0 || used != argLen) {
            return fail(err, SERR_INVALID_KEY_COMBINATION, restColumn);
        }
        if (cp >= 'A' && cp <= 'Z') {
            cp = cp - 'A' + 'a';
        }
        KeyStroke ks;
        if (!lookupKey(layout, cp, ks)) {
            return fail(err, SERR_UNMAPPABLE_CHARACTER, restColumn);
        }
        cmd.modifiers = static_cast<uint8_t>(mods | ks.modifiers);
        cmd.usage = ks.usage;
        cmd.hasKey = true;
        return true;
    }
    return fail(err, SERR_UNKNOWN_COMMAND, wordStart + 1);
}

void validateScript(const char* text, size_t len, Layout layout, ValidationReport& report) {
    report.lineCount = 0;
    report.errorCount = 0;
    report.reported = 0;
    size_t pos = 0;
    const char* line = nullptr;
    size_t lineLen = 0;
    size_t lineNo = 0;
    bool repeatAllowed = false;
    while (nextScriptLine(text, len, pos, line, lineLen)) {
        lineNo++;
        if (lineNo > kMaxLines) {
            report.errorCount++;
            if (report.reported < kMaxReportedIssues) {
                report.issues[report.reported].line = static_cast<uint16_t>(kMaxLines + 1);
                report.issues[report.reported].code = SERR_TOO_MANY_LINES;
                report.reported++;
            }
            break;
        }
        Command cmd;
        ParseError err;
        if (!parseLine(line, lineLen, layout, repeatAllowed, cmd, err)) {
            report.errorCount++;
            if (report.reported < kMaxReportedIssues) {
                report.issues[report.reported].line = static_cast<uint16_t>(lineNo);
                report.issues[report.reported].code = err.code;
                report.reported++;
            }
            repeatAllowed = false;
            continue;
        }
        if (cmd.type == CommandType::Nop) {
            continue;
        }
        repeatAllowed = cmd.type != CommandType::Repeat;
    }
    report.lineCount = static_cast<uint16_t>(lineNo > kMaxLines ? kMaxLines : lineNo);
}

}
