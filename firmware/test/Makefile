SRC_DIR := ../DuckyESP
SOURCES := $(SRC_DIR)/ButtonDebouncer.cpp \
	$(SRC_DIR)/CommandProtocol.cpp \
	$(SRC_DIR)/Crc.cpp \
	$(SRC_DIR)/Crypto.cpp \
	$(SRC_DIR)/DeviceConfig.cpp \
	$(SRC_DIR)/DeviceStateManager.cpp \
	$(SRC_DIR)/ExecStateMachine.cpp \
	$(SRC_DIR)/KeyboardLayout.cpp \
	$(SRC_DIR)/LayoutTables.cpp \
	$(SRC_DIR)/OutputRouter.cpp \
	$(SRC_DIR)/Protocol.cpp \
	$(SRC_DIR)/ScriptExecutor.cpp \
	$(SRC_DIR)/ScriptExpression.cpp \
	$(SRC_DIR)/ScriptParser.cpp \
	$(SRC_DIR)/ScriptStore.cpp \
	$(SRC_DIR)/Utf8.cpp \
	test_main.cpp

CXXFLAGS := -std=c++17 -Wall -Wextra -g -fsanitize=address,undefined

all: run

duckyesp_tests: $(SOURCES)
	$(CXX) $(CXXFLAGS) -o $@ $(SOURCES)

run: duckyesp_tests
	./duckyesp_tests

clean:
	rm -f duckyesp_tests

.PHONY: all run clean
