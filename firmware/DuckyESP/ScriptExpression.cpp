#include "ScriptExpression.h"

#include <string.h>

#include "Protocol.h"

namespace duckyesp {

void VariableTable::clear() {
    memset(names_, 0, sizeof(names_));
    memset(lengths_, 0, sizeof(lengths_));
    memset(values_, 0, sizeof(values_));
    count_ = 0;
}

void VariableTable::resetValues() {
    memset(values_, 0, sizeof(values_));
}

int VariableTable::find(const char* name, size_t len) const {
    for (size_t i = 0; i < count_; i++) {
        if (lengths_[i] == len && memcmp(names_[i], name, len) == 0) {
            return static_cast<int>(i);
        }
    }
    return -1;
}

int VariableTable::declare(const char* name, size_t len) {
    if (len == 0 || len > kMaxVariableName) {
        return -1;
    }
    int existing = find(name, len);
    if (existing >= 0) {
        return existing;
    }
    if (count_ >= kMaxVariables) {
        return -1;
    }
    memcpy(names_[count_], name, len);
    names_[count_][len] = 0;
    lengths_[count_] = static_cast<uint8_t>(len);
    values_[count_] = 0;
    return static_cast<int>(count_++);
}

size_t scanVariableName(const char* s, size_t len) {
    size_t n = 0;
    while (n < len) {
        char c = s[n];
        bool letter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
        bool digit = c >= '0' && c <= '9';
        if (!(letter || (digit && n > 0))) {
            break;
        }
        n++;
    }
    return n;
}

namespace {

class Evaluator {
public:
    Evaluator(const char* s, size_t len, const VariableTable* vars, bool runtime)
        : s_(s), len_(len), pos_(0), vars_(vars), runtime_(runtime), suppress_(0), code_(SERR_NONE), offset_(0) {}

    bool run(int32_t& out, ExprError& err) {
        int64_t v = 0;
        skip();
        bool ok = pos_ < len_ ? parseOr(v, 0) : fail(SERR_MISSING_ARGUMENT, pos_);
        if (ok) {
            skip();
            if (pos_ < len_) {
                ok = fail(SERR_INVALID_EXPRESSION, pos_);
            }
        }
        if (!ok) {
            err.code = code_;
            err.offset = static_cast<uint16_t>(offset_ > 65535 ? 65535 : offset_);
            return false;
        }
        out = static_cast<int32_t>(v);
        return true;
    }

private:
    bool fail(uint8_t code, size_t offset) {
        if (code_ == SERR_NONE) {
            code_ = code;
            offset_ = offset;
        }
        return false;
    }

    void skip() {
        while (pos_ < len_ && (s_[pos_] == ' ' || s_[pos_] == '\t')) {
            pos_++;
        }
    }

    bool peek(char c) const { return pos_ < len_ && s_[pos_] == c; }

    bool match2(char a, char b) {
        if (pos_ + 1 < len_ && s_[pos_] == a && s_[pos_ + 1] == b) {
            pos_ += 2;
            return true;
        }
        return false;
    }

    bool narrow(int64_t value, int64_t& out) {
        if (value < INT32_MIN || value > INT32_MAX) {
            if (runtime_ && suppress_ == 0) {
                return fail(SERR_VALUE_OUT_OF_RANGE, pos_);
            }
            value = static_cast<int32_t>(static_cast<uint32_t>(static_cast<uint64_t>(value)));
        }
        out = value;
        return true;
    }

    bool parseOr(int64_t& v, size_t depth) {
        if (!parseAnd(v, depth)) {
            return false;
        }
        for (;;) {
            skip();
            if (!match2('|', '|')) {
                return true;
            }
            bool lhs = v != 0;
            int64_t r = 0;
            if (lhs) {
                suppress_++;
            }
            bool ok = parseAnd(r, depth);
            if (lhs) {
                suppress_--;
            }
            if (!ok) {
                return false;
            }
            v = (lhs || r != 0) ? 1 : 0;
        }
    }

    bool parseAnd(int64_t& v, size_t depth) {
        if (!parseCompare(v, depth)) {
            return false;
        }
        for (;;) {
            skip();
            if (!match2('&', '&')) {
                return true;
            }
            bool lhs = v != 0;
            int64_t r = 0;
            if (!lhs) {
                suppress_++;
            }
            bool ok = parseCompare(r, depth);
            if (!lhs) {
                suppress_--;
            }
            if (!ok) {
                return false;
            }
            v = (lhs && r != 0) ? 1 : 0;
        }
    }

    bool parseCompare(int64_t& v, size_t depth) {
        if (!parseAdd(v, depth)) {
            return false;
        }
        for (;;) {
            skip();
            int op = 0;
            if (match2('=', '=')) {
                op = 1;
            } else if (match2('!', '=')) {
                op = 2;
            } else if (match2('<', '=')) {
                op = 3;
            } else if (match2('>', '=')) {
                op = 4;
            } else if (peek('<')) {
                pos_++;
                op = 5;
            } else if (peek('>')) {
                pos_++;
                op = 6;
            } else {
                return true;
            }
            int64_t r = 0;
            if (!parseAdd(r, depth)) {
                return false;
            }
            bool result = false;
            switch (op) {
                case 1: result = v == r; break;
                case 2: result = v != r; break;
                case 3: result = v <= r; break;
                case 4: result = v >= r; break;
                case 5: result = v < r; break;
                default: result = v > r; break;
            }
            v = result ? 1 : 0;
        }
    }

    bool parseAdd(int64_t& v, size_t depth) {
        if (!parseMul(v, depth)) {
            return false;
        }
        for (;;) {
            skip();
            if (!peek('+') && !peek('-')) {
                return true;
            }
            bool plus = s_[pos_] == '+';
            pos_++;
            int64_t r = 0;
            if (!parseMul(r, depth)) {
                return false;
            }
            if (!narrow(plus ? v + r : v - r, v)) {
                return false;
            }
        }
    }

    bool parseMul(int64_t& v, size_t depth) {
        if (!parseUnary(v, depth)) {
            return false;
        }
        for (;;) {
            skip();
            if (!peek('*') && !peek('/') && !peek('%')) {
                return true;
            }
            char op = s_[pos_];
            pos_++;
            int64_t r = 0;
            if (!parseUnary(r, depth)) {
                return false;
            }
            int64_t t = 0;
            if (op == '*') {
                t = v * r;
            } else if (r == 0) {
                if (runtime_ && suppress_ == 0) {
                    return fail(SERR_DIVISION_BY_ZERO, pos_);
                }
                t = 0;
            } else {
                t = op == '/' ? v / r : v % r;
            }
            if (!narrow(t, v)) {
                return false;
            }
        }
    }

    bool parseUnary(int64_t& v, size_t depth) {
        skip();
        if (peek('!') || peek('-')) {
            bool logical = s_[pos_] == '!';
            if (depth + 1 > kMaxExpressionDepth) {
                return fail(SERR_INVALID_EXPRESSION, pos_);
            }
            pos_++;
            int64_t r = 0;
            if (!parseUnary(r, depth + 1)) {
                return false;
            }
            if (logical) {
                v = r == 0 ? 1 : 0;
                return true;
            }
            return narrow(-r, v);
        }
        return parsePrimary(v, depth);
    }

    bool parsePrimary(int64_t& v, size_t depth) {
        skip();
        if (pos_ >= len_) {
            return fail(SERR_INVALID_EXPRESSION, pos_);
        }
        char c = s_[pos_];
        if (c == '(') {
            if (depth + 1 > kMaxExpressionDepth) {
                return fail(SERR_INVALID_EXPRESSION, pos_);
            }
            pos_++;
            if (!parseOr(v, depth + 1)) {
                return false;
            }
            skip();
            if (!peek(')')) {
                return fail(SERR_INVALID_EXPRESSION, pos_);
            }
            pos_++;
            return true;
        }
        if (c >= '0' && c <= '9') {
            size_t start = pos_;
            int64_t n = 0;
            while (pos_ < len_ && s_[pos_] >= '0' && s_[pos_] <= '9') {
                n = n * 10 + (s_[pos_] - '0');
                if (n > INT32_MAX) {
                    return fail(SERR_VALUE_OUT_OF_RANGE, start);
                }
                pos_++;
            }
            v = n;
            return true;
        }
        if (c == '$') {
            size_t start = pos_;
            size_t n = scanVariableName(s_ + pos_ + 1, len_ - pos_ - 1);
            if (n == 0 || n > kMaxVariableName) {
                return fail(SERR_INVALID_EXPRESSION, start);
            }
            if (vars_ != nullptr) {
                int index = vars_->find(s_ + pos_ + 1, n);
                if (index < 0) {
                    return fail(SERR_UNDEFINED_VARIABLE, start);
                }
                v = vars_->get(index);
            } else {
                v = 0;
            }
            pos_ += 1 + n;
            return true;
        }
        size_t start = pos_;
        size_t n = 0;
        while (start + n < len_ && ((s_[start + n] >= 'A' && s_[start + n] <= 'Z') || (s_[start + n] >= 'a' && s_[start + n] <= 'z'))) {
            n++;
        }
        if (n == 4 && memcmp(s_ + start, "TRUE", 4) == 0) {
            v = 1;
            pos_ += n;
            return true;
        }
        if (n == 5 && memcmp(s_ + start, "FALSE", 5) == 0) {
            v = 0;
            pos_ += n;
            return true;
        }
        return fail(SERR_INVALID_EXPRESSION, start);
    }

    const char* s_;
    size_t len_;
    size_t pos_;
    const VariableTable* vars_;
    bool runtime_;
    int suppress_;
    uint8_t code_;
    size_t offset_;
};

}

bool evaluateExpression(const char* s, size_t len, const VariableTable* vars, bool runtime, int32_t& out, ExprError& err) {
    Evaluator evaluator(s, len, vars, runtime);
    return evaluator.run(out, err);
}

}
