#pragma once

#include <stddef.h>
#include <stdint.h>

#include "Config.h"

namespace duckyesp {

class VariableTable {
public:
    VariableTable() { clear(); }

    void clear();
    void resetValues();
    int find(const char* name, size_t len) const;
    int declare(const char* name, size_t len);
    int32_t get(int index) const { return values_[index]; }
    void set(int index, int32_t value) { values_[index] = value; }
    size_t count() const { return count_; }

private:
    char names_[kMaxVariables][kMaxVariableName + 1];
    uint8_t lengths_[kMaxVariables];
    int32_t values_[kMaxVariables];
    size_t count_;
};

struct ExprError {
    uint8_t code;
    uint16_t offset;
};

size_t scanVariableName(const char* s, size_t len);

bool evaluateExpression(const char* s, size_t len, const VariableTable* vars, bool runtime, int32_t& out, ExprError& err);

}
