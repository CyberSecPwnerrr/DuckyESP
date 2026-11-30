#pragma once

#include <stddef.h>
#include <stdint.h>

#include <atomic>

#include "DeviceConfig.h"
#include "ExecStateMachine.h"
#include "HidSink.h"
#include "Platform.h"
#include "ScriptExecutor.h"
#include "ScriptStore.h"

namespace duckyesp {

class DeviceStateManager {
public:
    DeviceStateManager(HidSink& sink, ConfigStore& store, Platform& platform);

    void init();
    void tick(uint32_t now);

    void abortFromButton();
    void abortFromLink();

    DeviceConfig& config() { return config_; }
    const DeviceConfig& config() const { return config_; }
    Credentials& credentials() { return credentials_; }
    ScriptStore& script() { return script_; }
    ScriptExecutor& executor() { return executor_; }
    ExecStateMachine& machine() { return machine_; }
    ConfigStore& configStore() { return store_; }
    Platform& platform() { return platform_; }

    bool authenticated() const { return authenticated_.load(); }
    void setAuthenticated(bool value) { authenticated_.store(value); }

    bool saveConfig();
    bool saveCredentials();

private:
    HidSink& sink_;
    ConfigStore& store_;
    Platform& platform_;
    DeviceConfig config_;
    Credentials credentials_;
    ScriptStore script_;
    ExecStateMachine machine_;
    ScriptExecutor executor_;
    std::atomic<bool> authenticated_;
};

}
