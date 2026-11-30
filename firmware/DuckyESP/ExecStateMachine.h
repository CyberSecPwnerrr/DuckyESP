#pragma once

#include <stdint.h>

namespace duckyesp {

enum class ExecState : uint8_t {
    Idle = 0,
    Ready = 1,
    Running = 2,
    Paused = 3,
    Completed = 4,
    Stopped = 5,
    Aborted = 6,
    Error = 7,
    Receiving = 8
};

enum class ExecEvent : uint8_t {
    BeginTransfer,
    TransferComplete,
    TransferFailed,
    Start,
    Pause,
    Resume,
    Stop,
    Abort,
    Finished,
    Fail,
    Reset
};

class ExecStateMachine {
public:
    ExecStateMachine() : state_(ExecState::Idle) {}
    ExecState state() const { return state_; }
    bool apply(ExecEvent event);
    bool canApply(ExecEvent event) const;
    static bool transition(ExecState from, ExecEvent event, ExecState& to);

private:
    ExecState state_;
};

}
