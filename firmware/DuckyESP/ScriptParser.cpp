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
    {"MENU", 0x65}, {"APP", 0x65}, {"PRINTSCREEN", 0x46}, {"SCROLLLOCK", 0x47}, {"PAUSE", 0x48},
    {"BREAK", 0x48}, {"NUMLOCK", 0x53}, {"KP_SLASH", 0x54}, {"KP_ASTERISK", 0x55}, {"KP_MINUS", 0x56},
    {"KP_PLUS", 0x57}, {"KP_ENTER", 0x58}, {"KP_1", 0x59}, {"KP_2", 0x5A}, {"KP_3", 0x5B},
    {"KP_4", 0x5C}, {"KP_5", 0x5D}, {"KP_6", 0x5E}, {"KP_7", 0x5F}, {"KP_8", 0x60},
    {"KP_9", 0x61}, {"KP_0", 0x62}, {"KP_DOT", 0x63}, {"KP_EQUAL", 0x67}, {"F13", 0x68},
    {"F14", 0x69}, {"F15", 0x6A}, {"F16", 0x6B}, {"F17", 0x6C}, {"F18", 0x6D},
    {"F19", 0x6E}, {"F20", 0x6F}, {"F21", 0x70}, {"F22", 0x71}, {"F23", 0x72},
    {"F24", 0x73}, {"UPARROW", 0x52}, {"DOWNARROW", 0x51}, {"LEFTARROW", 0x50}, {"RIGHTARROW", 0x4F},
    {"PAGE_UP", 0x4B}, {"PAGE_DOWN", 0x4E}, {"CAPS_LOCK", 0x39}, {"NUM_LOCK", 0x53}, {"SCROLL_LOCK", 0x47},
    {"PRINT_SCREEN", 0x46}, {"POWER", 0x66}, {"HELP", 0x75}, {"SELECT", 0x77}, {"UNDO", 0x7A},
    {"CUT", 0x7B}, {"COPY", 0x7C}, {"PASTE", 0x7D}, {"FIND", 0x7E}, {"MUTE", 0x7F}};

struct ModifierName {
    const char* name;
    uint8_t bit;
};

const ModifierName kModifiers[] = {
    {"CTRL", kModLeftCtrl}, {"CONTROL", kModLeftCtrl}, {"SHIFT", kModLeftShift},
    {"ALT", kModLeftAlt}, {"GUI", kModLeftGui}, {"WINDOWS", kModLeftGui}, {"WIN", kModLeftGui},
    {"COMMAND", kModLeftGui}, {"CMD", kModLeftGui}, {"SUPER", kModLeftGui}, {"META", kModLeftGui},
    {"OPTION", kModLeftAlt}, {"OPT", kModLeftAlt}, {"RCTRL", 0x10}, {"RCONTROL", 0x10},
    {"RSHIFT", 0x20}, {"RALT", 0x40}, {"ALTGR", 0x40}, {"RGUI", 0x80},
    {"RWINDOWS", 0x80}, {"RCOMMAND", 0x80}, {"RSUPER", 0x80}, {"ROPTION", 0x40}};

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

bool parseKeySpec(const char* s, size_t len, Layout layout, size_t column, uint8_t& mods, Command& cmd, ParseError& err) {
    const char* p = s;
    size_t n = len;
    for (;;) {
        while (n > 0 && isBlank(p[0])) {
            p++;
            n--;
        }
        size_t t = 0;
        while (t < n && !isBlank(p[t])) {
            t++;
        }
        uint8_t m = 0;
        if (t == 0 || !parseModifierWord(p, t, m) || (mods & m) != 0) {
            break;
        }
        mods |= m;
        p += t;
        n -= t;
    }
    while (n > 0 && isBlank(p[n - 1])) {
        n--;
    }
    cmd.modifiers = mods;
    size_t col = column + static_cast<size_t>(p - s);
    if (n == 0) {
        return true;
    }
    uint8_t namedUsage = 0;
    if (findNamedKey(p, n, namedUsage)) {
        cmd.usage = namedUsage;
        cmd.hasKey = true;
        return true;
    }
    uint32_t cp = 0;
    size_t used = decodeUtf8(p, n, cp);
    if (used == 0 || used != n) {
        return fail(err, SERR_INVALID_KEY_COMBINATION, col);
    }
    if (cp >= 'A' && cp <= 'Z') {
        cp = cp - 'A' + 'a';
    }
    KeyStroke ks;
    if (!lookupKey(layout, cp, ks)) {
        return fail(err, SERR_UNMAPPABLE_CHARACTER, col);
    }
    cmd.modifiers = static_cast<uint8_t>(mods | ks.modifiers);
    cmd.usage = ks.usage;
    cmd.hasKey = true;
    return true;
}

bool checkExpression(const char* expr, size_t exprLen, size_t column, const VariableTable* vars, ParseError& err) {
    int32_t value = 0;
    ExprError ee;
    if (!evaluateExpression(expr, exprLen, vars, false, value, ee)) {
        return fail(err, ee.code, column + ee.offset);
    }
    return true;
}

bool startsWithWord(const char* s, size_t len, const char* word, size_t& wordLen) {
    wordLen = strlen(word);
    return len >= wordLen && memcmp(s, word, wordLen) == 0 && (len == wordLen || isBlank(s[wordLen]));
}

bool parseAssignment(const char* s, size_t len, size_t column, const VariableTable* vars, bool declaring, Command& cmd,
                     ParseError& err) {
    if (len == 0 || s[0] != '$') {
        return fail(err, len == 0 ? SERR_MISSING_ARGUMENT : SERR_INVALID_ARGUMENT, column);
    }
    size_t n = scanVariableName(s + 1, len - 1);
    if (n == 0 || n > kMaxVariableName) {
        return fail(err, SERR_INVALID_ARGUMENT, column);
    }
    size_t i = 1 + n;
    while (i < len && isBlank(s[i])) {
        i++;
    }
    if (i >= len || s[i] != '=' || (i + 1 < len && s[i + 1] == '=')) {
        return fail(err, SERR_INVALID_ARGUMENT, column + (i < len ? i : len));
    }
    i++;
    const char* expr = s + i;
    size_t exprLen = len - i;
    trim(expr, exprLen);
    size_t exprColumn = column + static_cast<size_t>(expr - s);
    if (exprLen == 0) {
        return fail(err, SERR_MISSING_ARGUMENT, column + i);
    }
    if (!declaring && vars != nullptr && vars->find(s + 1, n) < 0) {
        return fail(err, SERR_UNDEFINED_VARIABLE, column);
    }
    if (!checkExpression(expr, exprLen, exprColumn, vars, err)) {
        return false;
    }
    cmd.type = declaring ? CommandType::Var : CommandType::Assign;
    cmd.name = s + 1;
    cmd.nameLen = n;
    cmd.expr = expr;
    cmd.exprLen = exprLen;
    return true;
}

bool parseCondition(const char* arg, size_t argLen, bool needThen, size_t column, const VariableTable* vars, CommandType type,
                    Command& cmd, ParseError& err) {
    if (argLen == 0) {
        return fail(err, SERR_MISSING_ARGUMENT, column);
    }
    const char* expr = arg;
    size_t exprLen = argLen;
    if (needThen) {
        bool hasThen = exprLen >= 4 && memcmp(expr + exprLen - 4, "THEN", 4) == 0 &&
                       (exprLen == 4 || isBlank(expr[exprLen - 5]) || expr[exprLen - 5] == ')');
        if (!hasThen) {
            return fail(err, SERR_INVALID_ARGUMENT, column + argLen);
        }
        exprLen -= 4;
        while (exprLen > 0 && isBlank(expr[exprLen - 1])) {
            exprLen--;
        }
    }
    if (exprLen == 0) {
        return fail(err, SERR_MISSING_ARGUMENT, column);
    }
    if (!checkExpression(expr, exprLen, column + static_cast<size_t>(expr - arg), vars, err)) {
        return false;
    }
    cmd.type = type;
    cmd.expr = expr;
    cmd.exprLen = exprLen;
    return true;
}

bool isExpressionArgument(const char* arg, size_t argLen) {
    return argLen > 0 && (arg[0] == '$' || arg[0] == '(');
}

bool lineWordIs(const char* line, size_t len, const char* name) {
    size_t i = 0;
    while (i < len && isBlank(line[i])) {
        i++;
    }
    size_t start = i;
    while (i < len && !isBlank(line[i])) {
        i++;
    }
    size_t end = i;
    while (i < len && isBlank(line[i])) {
        i++;
    }
    return i == len && equalsToken(line + start, end - start, name);
}

}

bool isBlockCommentStart(const char* line, size_t len) {
    return lineWordIs(line, len, "REM_BLOCK");
}

bool isBlockCommentEnd(const char* line, size_t len) {
    return lineWordIs(line, len, "END_REM");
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

bool parseLine(const char* line, size_t len, Layout layout, bool repeatAllowed, Command& cmd, ParseError& err,
               const VariableTable* vars) {
    cmd.type = CommandType::Nop;
    cmd.value = 0;
    cmd.modifiers = 0;
    cmd.usage = 0;
    cmd.hasKey = false;
    cmd.text = nullptr;
    cmd.textLen = 0;
    cmd.expr = nullptr;
    cmd.exprLen = 0;
    cmd.name = nullptr;
    cmd.nameLen = 0;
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

    if (equalsToken(word, wordLen, "REM") || equalsToken(word, wordLen, "REM_BLOCK") ||
        equalsToken(word, wordLen, "END_REM")) {
        return true;
    }
    if (line[wordStart] == '$') {
        return parseAssignment(line + wordStart, len - wordStart, wordStart + 1, vars, false, cmd, err);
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

    if (equalsToken(word, wordLen, "VAR")) {
        return parseAssignment(arg, argLen, restColumn, vars, true, cmd, err);
    }
    if (equalsToken(word, wordLen, "IF")) {
        return parseCondition(arg, argLen, true, restColumn, vars, CommandType::If, cmd, err);
    }
    if (equalsToken(word, wordLen, "ELSE")) {
        size_t ifLen = 0;
        if (argLen == 0) {
            cmd.type = CommandType::Else;
            return true;
        }
        if (!startsWithWord(arg, argLen, "IF", ifLen)) {
            return fail(err, SERR_UNEXPECTED_ARGUMENT, restColumn);
        }
        const char* cond = arg + ifLen;
        size_t condLen = argLen - ifLen;
        trim(cond, condLen);
        return parseCondition(cond, condLen, true, restColumn + ifLen, vars, CommandType::ElseIf, cmd, err);
    }
    if (equalsToken(word, wordLen, "END_IF") || equalsToken(word, wordLen, "END_WHILE")) {
        if (argLen != 0) {
            return fail(err, SERR_UNEXPECTED_ARGUMENT, restColumn);
        }
        cmd.type = wordLen == 6 ? CommandType::EndIf : CommandType::EndWhile;
        return true;
    }
    if (equalsToken(word, wordLen, "WHILE")) {
        return parseCondition(arg, argLen, false, restColumn, vars, CommandType::While, cmd, err);
    }

    if (equalsToken(word, wordLen, "DELAY")) {
        uint32_t value = 0;
        if (isExpressionArgument(arg, argLen)) {
            if (!checkExpression(arg, argLen, restColumn, vars, err)) {
                return false;
            }
            cmd.type = CommandType::Delay;
            cmd.expr = arg;
            cmd.exprLen = argLen;
            return true;
        }
        if (!parseNumber(arg, argLen, kMinDelayMs, kMaxDelayMs, restColumn, value, err)) {
            return false;
        }
        cmd.type = CommandType::Delay;
        cmd.value = value;
        return true;
    }
    if (equalsToken(word, wordLen, "DEFAULT_DELAY") || equalsToken(word, wordLen, "DEFAULTDELAY") ||
        equalsToken(word, wordLen, "DEFAULT_CHAR_DELAY") || equalsToken(word, wordLen, "DEFAULTCHARDELAY")) {
        uint32_t value = 0;
        if (!parseNumber(arg, argLen, 0, kMaxDefaultDelayMs, restColumn, value, err)) {
            return false;
        }
        cmd.type = CommandType::DefaultDelay;
        cmd.value = value;
        return true;
    }
    if (equalsToken(word, wordLen, "HOLD")) {
        if (argLen == 0) {
            return fail(err, SERR_MISSING_ARGUMENT, restColumn);
        }
        uint8_t holdMods = 0;
        cmd.type = CommandType::Hold;
        if (!parseKeySpec(arg, argLen, layout, restColumn, holdMods, cmd, err)) {
            return false;
        }
        return true;
    }
    if (equalsToken(word, wordLen, "RELEASE")) {
        uint8_t releaseMods = 0;
        cmd.type = argLen == 0 ? CommandType::ReleaseAll : CommandType::Release;
        if (argLen == 0) {
            return true;
        }
        return parseKeySpec(arg, argLen, layout, restColumn, releaseMods, cmd, err);
    }
    if (equalsToken(word, wordLen, "REPEAT")) {
        uint32_t value = 0;
        if (!repeatAllowed) {
            return fail(err, SERR_REPEAT_WITHOUT_TARGET, 1);
        }
        if (isExpressionArgument(arg, argLen)) {
            if (!checkExpression(arg, argLen, restColumn, vars, err)) {
                return false;
            }
            cmd.type = CommandType::Repeat;
            cmd.expr = arg;
            cmd.exprLen = argLen;
            return true;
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
        return parseKeySpec(arg, argLen, layout, restColumn, mods, cmd, err);
    }
    return fail(err, SERR_UNKNOWN_COMMAND, wordStart + 1);
}

ControlKind classifyControl(const char* line, size_t len) {
    size_t i = 0;
    while (i < len && isBlank(line[i])) {
        i++;
    }
    size_t start = i;
    while (i < len && !isBlank(line[i])) {
        i++;
    }
    const char* word = line + start;
    size_t wordLen = i - start;
    if (equalsToken(word, wordLen, "IF")) {
        return ControlKind::If;
    }
    if (equalsToken(word, wordLen, "WHILE")) {
        return ControlKind::While;
    }
    if (equalsToken(word, wordLen, "END_IF")) {
        return ControlKind::EndIf;
    }
    if (equalsToken(word, wordLen, "END_WHILE")) {
        return ControlKind::EndWhile;
    }
    if (equalsToken(word, wordLen, "ELSE")) {
        while (i < len && isBlank(line[i])) {
            i++;
        }
        size_t ifLen = 0;
        if (startsWithWord(line + i, len - i, "IF", ifLen)) {
            return ControlKind::ElseIf;
        }
        return ControlKind::Else;
    }
    return ControlKind::None;
}

bool isControlCommand(CommandType type) {
    switch (type) {
        case CommandType::Var:
        case CommandType::Assign:
        case CommandType::If:
        case CommandType::ElseIf:
        case CommandType::Else:
        case CommandType::EndIf:
        case CommandType::While:
        case CommandType::EndWhile:
            return true;
        default:
            return false;
    }
}

bool parseVarHeader(const char* line, size_t len, const char*& name, size_t& nameLen, const char*& expr, size_t& exprLen) {
    size_t i = 0;
    while (i < len && isBlank(line[i])) {
        i++;
    }
    size_t wordLen = 0;
    if (!startsWithWord(line + i, len - i, "VAR", wordLen) || i + wordLen >= len) {
        return false;
    }
    i += wordLen;
    while (i < len && isBlank(line[i])) {
        i++;
    }
    if (i >= len || line[i] != '$') {
        return false;
    }
    size_t n = scanVariableName(line + i + 1, len - i - 1);
    if (n == 0 || n > kMaxVariableName) {
        return false;
    }
    name = line + i + 1;
    nameLen = n;
    i += 1 + n;
    while (i < len && isBlank(line[i])) {
        i++;
    }
    if (i >= len || line[i] != '=' || (i + 1 < len && line[i + 1] == '=')) {
        return false;
    }
    i++;
    expr = line + i;
    exprLen = len - i;
    trim(expr, exprLen);
    return exprLen > 0;
}

void collectVariables(const char* text, size_t len, VariableTable& vars) {
    size_t pos = 0;
    const char* line = nullptr;
    size_t lineLen = 0;
    bool inBlock = false;
    while (nextScriptLine(text, len, pos, line, lineLen)) {
        if (inBlock) {
            inBlock = !isBlockCommentEnd(line, lineLen);
            continue;
        }
        if (isBlockCommentStart(line, lineLen)) {
            inBlock = true;
            continue;
        }
        const char* name = nullptr;
        const char* expr = nullptr;
        size_t nameLen = 0;
        size_t exprLen = 0;
        if (parseVarHeader(line, lineLen, name, nameLen, expr, exprLen)) {
            vars.declare(name, nameLen);
        }
    }
}

void validateScript(const char* text, size_t len, Layout layout, ValidationReport& report) {
    struct Open {
        ControlKind kind;
        bool elseSeen;
        uint16_t line;
    };
    report.lineCount = 0;
    report.errorCount = 0;
    report.reported = 0;
    size_t pos = 0;
    const char* line = nullptr;
    size_t lineLen = 0;
    size_t lineNo = 0;
    bool repeatAllowed = false;
    bool inBlock = false;
    bool truncated = false;
    VariableTable vars;
    Open stack[kMaxBlockDepth];
    size_t depth = 0;
    size_t overflow = 0;
    auto addIssue = [&report](size_t issueLine, uint8_t code) {
        report.errorCount++;
        if (report.reported < kMaxReportedIssues) {
            report.issues[report.reported].line = static_cast<uint16_t>(issueLine > 65535 ? 65535 : issueLine);
            report.issues[report.reported].code = code;
            report.reported++;
        }
    };
    while (nextScriptLine(text, len, pos, line, lineLen)) {
        lineNo++;
        if (inBlock) {
            inBlock = !isBlockCommentEnd(line, lineLen);
            continue;
        }
        if (isBlockCommentStart(line, lineLen)) {
            inBlock = true;
            continue;
        }
        if (lineNo > kMaxLines) {
            addIssue(kMaxLines + 1, SERR_TOO_MANY_LINES);
            truncated = true;
            break;
        }
        Command cmd;
        ParseError err;
        bool parsed = parseLine(line, lineLen, layout, repeatAllowed, cmd, err, &vars);
        if (!parsed) {
            addIssue(lineNo, err.code);
            repeatAllowed = false;
        }
        const char* varName = nullptr;
        const char* varExpr = nullptr;
        size_t varNameLen = 0;
        size_t varExprLen = 0;
        if (parseVarHeader(line, lineLen, varName, varNameLen, varExpr, varExprLen) && vars.declare(varName, varNameLen) < 0 &&
            parsed) {
            addIssue(lineNo, SERR_TOO_MANY_VARIABLES);
            parsed = false;
            repeatAllowed = false;
        }
        ControlKind kind = classifyControl(line, lineLen);
        uint8_t blockError = SERR_NONE;
        switch (kind) {
            case ControlKind::If:
            case ControlKind::While:
                if (depth >= kMaxBlockDepth) {
                    overflow++;
                    blockError = SERR_BLOCK_TOO_DEEP;
                } else {
                    stack[depth].kind = kind;
                    stack[depth].elseSeen = false;
                    stack[depth].line = static_cast<uint16_t>(lineNo > 65535 ? 65535 : lineNo);
                    depth++;
                }
                break;
            case ControlKind::ElseIf:
            case ControlKind::Else:
                if (overflow > 0) {
                    break;
                }
                if (depth == 0 || stack[depth - 1].kind != ControlKind::If || stack[depth - 1].elseSeen) {
                    blockError = SERR_UNMATCHED_BLOCK;
                } else if (kind == ControlKind::Else) {
                    stack[depth - 1].elseSeen = true;
                }
                break;
            case ControlKind::EndIf:
            case ControlKind::EndWhile:
                if (overflow > 0) {
                    overflow--;
                } else if (depth == 0 ||
                           stack[depth - 1].kind != (kind == ControlKind::EndIf ? ControlKind::If : ControlKind::While)) {
                    blockError = SERR_UNMATCHED_BLOCK;
                } else {
                    depth--;
                }
                break;
            default:
                break;
        }
        if (blockError != SERR_NONE && parsed) {
            addIssue(lineNo, blockError);
            parsed = false;
            repeatAllowed = false;
        }
        if (!parsed || cmd.type == CommandType::Nop) {
            continue;
        }
        repeatAllowed = cmd.type != CommandType::Repeat && !isControlCommand(cmd.type);
    }
    if (!truncated) {
        while (depth > 0) {
            depth--;
            addIssue(stack[depth].line, SERR_UNMATCHED_BLOCK);
        }
    }
    report.lineCount = static_cast<uint16_t>(lineNo > kMaxLines ? kMaxLines : lineNo);
}

}
