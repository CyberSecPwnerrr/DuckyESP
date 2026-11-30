#include "ExecStateMachine.h"

namespace duckyesp {

namespace {

bool isTerminal(ExecState s) {
    return s == ExecState::Completed || s == ExecState::Stopped || s == ExecState::Aborted || s == ExecState::Error;
}

}

bool ExecStateMachine::transition(ExecState from, ExecEvent event, ExecState& to) {
    to = from;
    if (event == ExecEvent::Reset) {
        to = ExecState::Idle;
        return true;
    }
    if (event == ExecEvent::Abort) {
        if (from == ExecState::Running || from == ExecState::Paused) {
            to = ExecState::Aborted;
        }
        return true;
    }
    switch (from) {
        case ExecState::Idle:
            if (event == ExecEvent::BeginTransfer) {
                to = ExecState::Receiving;
                return true;
            }
            return false;
        case ExecState::Receiving:
            if (event == ExecEvent::TransferComplete) {
                to = ExecState::Ready;
                return true;
            }
            if (event == ExecEvent::TransferFailed) {
                to = ExecState::Idle;
                return true;
            }
            if (event == ExecEvent::BeginTransfer) {
                to = ExecState::Receiving;
                return true;
            }
            return false;
        case ExecState::Ready:
            if (event == ExecEvent::Start) {
                to = ExecState::Running;
                return true;
            }
            if (event == ExecEvent::BeginTransfer) {
                to = ExecState::Receiving;
                return true;
            }
            return false;
        case ExecState::Running:
            if (event == ExecEvent::Pause) {
                to = ExecState::Paused;
                return true;
            }
            if (event == ExecEvent::Stop) {
                to = ExecState::Stopped;
                return true;
            }
            if (event == ExecEvent::Finished) {
                to = ExecState::Completed;
                return true;
            }
            if (event == ExecEvent::Fail) {
                to = ExecState::Error;
                return true;
            }
            return false;
        case ExecState::Paused:
            if (event == ExecEvent::Resume) {
                to = ExecState::Running;
                return true;
            }
            if (event == ExecEvent::Stop) {
                to = ExecState::Stopped;
                return true;
            }
            return false;
        default:
            if (isTerminal(from)) {
                if (event == ExecEvent::Start) {
                    to = ExecState::Running;
                    return true;
                }
                if (event == ExecEvent::BeginTransfer) {
                    to = ExecState::Receiving;
                    return true;
                }
            }
            return false;
    }
}

bool ExecStateMachine::canApply(ExecEvent event) const {
    ExecState to;
    return transition(state_, event, to);
}

bool ExecStateMachine::apply(ExecEvent event) {
    ExecState to;
    if (!transition(state_, event, to)) {
        return false;
    }
    state_ = to;
    return true;
}

}
