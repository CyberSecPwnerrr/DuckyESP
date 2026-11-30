#include "DeviceStateManager.h"

#include <string.h>

namespace duckyesp {

DeviceStateManager::DeviceStateManager(HidSink& sink, ConfigStore& store, Platform& platform)
    : sink_(sink), store_(store), platform_(platform), executor_(sink, machine_), authenticated_(false) {
    setDefaultConfig(config_);
    memset(&credentials_, 0, sizeof(credentials_));
}

void DeviceStateManager::init() {
    DeviceConfig loaded;
    setDefaultConfig(loaded);
    if (store_.loadConfig(loaded)) {
        config_ = loaded;
    }
    if (!store_.loadCredentials(credentials_)) {
        credentials_.valid = false;
    }
    executor_.setOptions(config_.startDelayMs, config_.abortOnError);
}

void DeviceStateManager::tick(uint32_t now) {
    ExecState s = machine_.state();
    if (sink_.blocked() && (s == ExecState::Running || s == ExecState::Paused)) {
        executor_.abort(now);
        return;
    }
    if ((s == ExecState::Running || s == ExecState::Paused) &&
        ((config_.outputMode == kOutputModeBle) || config_.stopOnDisconnect) &&
        !platform_.usbReady()) {
        executor_.abort(now);
        return;
    }
    executor_.tick(now);
}

void DeviceStateManager::abortFromButton() {
    sink_.block();
}

void DeviceStateManager::abortFromLink() {
    if (authenticated_.load()) {
        sink_.block();
    }
}

bool DeviceStateManager::saveConfig() {
    return store_.saveConfig(config_);
}

bool DeviceStateManager::saveCredentials() {
    return store_.saveCredentials(credentials_);
}

}
