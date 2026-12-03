#pragma once

#include <stddef.h>
#include <stdint.h>

#include "Config.h"
#include "KeyboardLayout.h"
#include "Protocol.h"
#include "ScriptExpression.h"

namespace duckyesp {

enum class CommandType : uint8_t {
    Nop,
    Text,
    TextLine,
    Delay,
    Key,
    Repeat,
    DefaultDelay,
    Hold,
    Release,
    ReleaseAll,
    Var,
    Assign,
    If,
    ElseIf,
    Else,
    EndIf,
    While,
    EndWhile
};

enum class ControlKind : uint8_t { None, If, ElseIf, Else, EndIf, While, EndWhile };

struct Command {
    CommandType type;
    uint32_t value;
    uint8_t modifiers;
    uint8_t usage;
    bool hasKey;
    const char* text;
    size_t textLen;
    const char* expr;
    size_t exprLen;
    const char* name;
    size_t nameLen;
};

struct ParseError {
    uint8_t code;
    uint16_t column;
};

struct ScriptIssue {
    uint16_t line;
    uint8_t code;
};

struct ValidationReport {
    uint16_t lineCount;
    uint16_t errorCount;
    uint8_t reported;
    ScriptIssue issues[kMaxReportedIssues];
};

bool nextScriptLine(const char* text, size_t len, size_t& pos, const char*& line, size_t& lineLen);

bool parseLine(const char* line, size_t len, Layout layout, bool repeatAllowed, Command& cmd, ParseError& err,
               const VariableTable* vars = nullptr);

ControlKind classifyControl(const char* line, size_t len);

bool parseVarHeader(const char* line, size_t len, const char*& name, size_t& nameLen, const char*& expr, size_t& exprLen);

void collectVariables(const char* text, size_t len, VariableTable& vars);

bool isControlCommand(CommandType type);

void validateScript(const char* text, size_t len, Layout layout, ValidationReport& report);

bool isBlockCommentStart(const char* line, size_t len);

bool isBlockCommentEnd(const char* line, size_t len);

size_t countScriptLines(const char* text, size_t len);

}
