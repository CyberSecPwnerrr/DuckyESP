#!/usr/bin/env python3
import argparse
import importlib.util
import os
import queue
import shutil
import subprocess
import sys
import threading
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent
FIRMWARE_DIR = ROOT / "firmware"
BAUD = 115200
# Not under AppData: Microsoft Store Python redirects AppData writes into a private sandbox,
# so the compiler (a child process) cannot find the temp response files and the link step fails.
BUILD_DIR = Path.home() / ".DuckyESP-build"
NOISE = ('"ARDUINO_USB_MODE" redefined', "this is the location of the previous definition")

BOARDS = {
    "ESP32-S3 (native USB + Bluetooth LE)": "esp32-s3",
}

KNOWN_BRIDGES = {
    0x10C4: "CP210x",
    0x1A86: "CH340/CH343",
    0x0403: "FTDI",
    0x303A: "Espressif USB",
    0x067B: "Prolific",
}


def pip_install(package, log):
    log(f"Installing {package} ...")
    subprocess.check_call([sys.executable, "-m", "pip", "install", "--upgrade", package])


def ensure_dependencies(log=print):
    if importlib.util.find_spec("serial") is None:
        pip_install("pyserial", log)
    if importlib.util.find_spec("platformio") is None:
        pip_install("platformio", log)


def list_serial_ports():
    from serial.tools import list_ports

    result = []
    for port in sorted(list_ports.comports(), key=lambda p: p.device):
        label = f"{port.device} - {port.description}"
        bridge = KNOWN_BRIDGES.get(port.vid) if port.vid else None
        if bridge:
            label += f"  [{bridge}]"
        result.append((port.device, label))
    return result


def build_command(environment, port=None, erase=False):
    command = [sys.executable, "-m", "platformio", "run", "-d", str(FIRMWARE_DIR), "-e", environment]
    if erase:
        command += ["-t", "erase", "--upload-port", port]
    elif port:
        command += ["-t", "upload", "--upload-port", port]
    return command


def run_command(command, log):
    log("$ " + " ".join(command))
    env = dict(os.environ)
    env["PYTHONUTF8"] = "1"
    env["PYTHONIOENCODING"] = "utf-8"
    env["PLATFORMIO_BUILD_DIR"] = str(BUILD_DIR)
    process = subprocess.Popen(
        command,
        cwd=str(FIRMWARE_DIR),
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        bufsize=1,
    )
    flags = {"manifest": False, "locked": False}
    for line in process.stdout:
        text = line.rstrip()
        if "MissingPackageManifestError" in text or "package.json' manifest" in text:
            flags["manifest"] = True
        if "being used by another process" in text:
            flags["locked"] = True
        if any(noise in text for noise in NOISE):
            continue
        log(text)
    process.wait()
    return process.returncode, flags


def clear_platform_cache(log):
    base = Path.home() / ".platformio"
    targets = [base / ".cache", FIRMWARE_DIR / ".pio", BUILD_DIR]
    platforms = base / "platforms"
    if platforms.exists():
        targets += [entry for entry in platforms.iterdir() if entry.name.startswith("espressif32")]
    for target in targets:
        if target.exists():
            log(f"Removing broken cache: {target}")
            shutil.rmtree(target, ignore_errors=True)


def run_with_recovery(command, log):
    code, flags = run_command(command, log)
    if code != 0 and flags["manifest"]:
        log("\nThe cached ESP32 platform package is damaged. Clearing it and trying once more.\n")
        clear_platform_cache(log)
        code, flags = run_command(command, log)
    if code != 0 and flags["locked"]:
        log("\nA build file was locked by another program. Waiting, clearing the build folder and trying once more.\n")
        time.sleep(4)
        shutil.rmtree(BUILD_DIR, ignore_errors=True)
        code, _ = run_command(command, log)
    return code


def read_serial(port, log, stop_event):
    import serial

    try:
        with serial.Serial(port, BAUD, timeout=0.2) as link:
            log(f"Listening on {port} at {BAUD} baud. The pairing PIN is printed at boot.")
            buffer = b""
            while not stop_event.is_set():
                chunk = link.read(256)
                if not chunk:
                    continue
                buffer += chunk
                while b"\n" in buffer:
                    line, buffer = buffer.split(b"\n", 1)
                    log(line.decode("utf-8", errors="replace").rstrip())
    except (serial.SerialException, OSError) as error:
        log(f"Serial error: {error}")
    log("Serial monitor stopped.")


def report_result(code, log, flashed):
    if code == 0:
        log("\nSUCCESS: " + ("firmware compiled and flashed." if flashed else "firmware compiled."))
        if flashed:
            log("Next: open the serial monitor to read the pairing PIN, then plug the native USB port into the target computer.")
    else:
        log(f"\nFAILED with exit code {code}.")
        if flashed:
            log("If the upload could not connect, hold the BOOT button on the ESP32-S3 while 'Connecting...' is shown.")
            log("Use the UART port of the board for flashing, check the cable carries data, and close other serial monitors.")


def run_cli(args):
    ensure_dependencies()
    ports = list_serial_ports()
    if args.list:
        for device, label in ports:
            print(label)
        return 0
    if args.build_only:
        code = run_with_recovery(build_command(args.env), print)
        report_result(code, print, False)
        return code
    port = args.port
    if not port:
        if not ports:
            print("No serial ports found. Connect the ESP32-S3 and install its USB driver (CP210x or CH340).")
            return 1
        for index, (_, label) in enumerate(ports, 1):
            print(f"  {index}. {label}")
        choice = input("Select port number: ").strip()
        if not choice.isdigit() or not 1 <= int(choice) <= len(ports):
            print("Invalid selection.")
            return 1
        port = ports[int(choice) - 1][0]
    if args.monitor:
        stop_event = threading.Event()
        try:
            read_serial(port, print, stop_event)
        except KeyboardInterrupt:
            stop_event.set()
        return 0
    code = run_with_recovery(build_command(args.env, port), print)
    report_result(code, print, True)
    return code


def run_gui():
    import tkinter as tk
    from tkinter import ttk
    from tkinter.scrolledtext import ScrolledText

    root = tk.Tk()
    root.title("DuckyESP Firmware Flasher")
    root.geometry("860x600")

    messages = queue.Queue()
    ports = []
    monitor = {"stop": None}

    frame = ttk.Frame(root, padding=12)
    frame.pack(fill="both", expand=True)

    ttk.Label(frame, text="USB / COM port").grid(row=0, column=0, sticky="w")
    port_box = ttk.Combobox(frame, state="readonly", width=60)
    port_box.grid(row=1, column=0, sticky="we", padx=(0, 8))
    refresh_button = ttk.Button(frame, text="Refresh")
    refresh_button.grid(row=1, column=1)

    ttk.Label(frame, text="Board").grid(row=2, column=0, sticky="w", pady=(10, 0))
    board_box = ttk.Combobox(frame, state="readonly", values=list(BOARDS.keys()), width=40)
    board_box.current(0)
    board_box.grid(row=3, column=0, sticky="w")

    buttons = ttk.Frame(frame)
    buttons.grid(row=4, column=0, columnspan=2, sticky="w", pady=12)
    compile_button = ttk.Button(buttons, text="Compile only")
    flash_button = ttk.Button(buttons, text="Compile and flash")
    erase_button = ttk.Button(buttons, text="Erase flash")
    monitor_button = ttk.Button(buttons, text="Show PIN (serial monitor)")
    compile_button.pack(side="left", padx=(0, 8))
    flash_button.pack(side="left", padx=(0, 8))
    erase_button.pack(side="left", padx=(0, 8))
    monitor_button.pack(side="left")

    output = ScrolledText(frame, height=20, state="disabled", font=("Consolas", 9))
    output.grid(row=5, column=0, columnspan=2, sticky="nsew")
    frame.columnconfigure(0, weight=1)
    frame.rowconfigure(5, weight=1)

    def log(text):
        messages.put(text)

    def pump():
        while True:
            try:
                text = messages.get_nowait()
            except queue.Empty:
                break
            output.configure(state="normal")
            output.insert("end", text + "\n")
            output.see("end")
            output.configure(state="disabled")
        root.after(80, pump)

    def set_busy(value):
        state = "disabled" if value else "normal"
        for widget in (compile_button, flash_button, erase_button, refresh_button):
            widget.configure(state=state)

    def stop_monitor():
        if monitor["stop"] is not None:
            monitor["stop"].set()
            monitor["stop"] = None
            monitor_button.configure(text="Show PIN (serial monitor)")

    def refresh_ports():
        ports.clear()
        ports.extend(list_serial_ports())
        port_box["values"] = [label for _, label in ports]
        if ports:
            port_box.current(0)
        else:
            port_box.set("")
            log("No serial ports found. Connect the ESP32-S3 and install its USB driver.")

    def selected_port():
        index = port_box.current()
        return ports[index][0] if 0 <= index < len(ports) else None

    def run_job(command, flashed):
        stop_monitor()

        def worker():
            code = run_with_recovery(command, log)
            report_result(code, log, flashed)
            root.after(0, lambda: set_busy(False))

        set_busy(True)
        threading.Thread(target=worker, daemon=True).start()

    def environment():
        return BOARDS[board_box.get()]

    def on_compile():
        run_job(build_command(environment()), False)

    def on_flash():
        port = selected_port()
        if not port:
            log("Select a COM port first.")
            return
        run_job(build_command(environment(), port), True)

    def on_erase():
        port = selected_port()
        if not port:
            log("Select a COM port first.")
            return
        run_job(build_command(environment(), port, erase=True), True)

    def on_monitor():
        if monitor["stop"] is not None:
            stop_monitor()
            return
        port = selected_port()
        if not port:
            log("Select a COM port first.")
            return
        stop_event = threading.Event()
        monitor["stop"] = stop_event
        monitor_button.configure(text="Stop serial monitor")
        threading.Thread(target=read_serial, args=(port, log, stop_event), daemon=True).start()

    def on_close():
        stop_monitor()
        root.destroy()

    refresh_button.configure(command=refresh_ports)
    compile_button.configure(command=on_compile)
    flash_button.configure(command=on_flash)
    erase_button.configure(command=on_erase)
    monitor_button.configure(command=on_monitor)
    root.protocol("WM_DELETE_WINDOW", on_close)

    refresh_ports()
    log("The first build downloads the ESP32 toolchain and libraries and needs internet access.")
    log("Select the UART port of the ESP32-S3 (not the native USB port) before flashing.")
    pump()
    root.mainloop()
    return 0


def main():
    parser = argparse.ArgumentParser(description="Compile and flash the DuckyESP ESP32-S3 firmware.")
    parser.add_argument("--cli", action="store_true", help="use the terminal instead of the window")
    parser.add_argument("--list", action="store_true", help="list serial ports and exit")
    parser.add_argument("--port", help="serial port, for example COM5")
    parser.add_argument("--env", default="esp32-s3", choices=sorted(BOARDS.values()), help="PlatformIO environment")
    parser.add_argument("--build-only", action="store_true", help="compile without flashing")
    parser.add_argument("--monitor", action="store_true", help="print the serial output (shows the pairing PIN) instead of flashing")
    args = parser.parse_args()

    if not FIRMWARE_DIR.joinpath("platformio.ini").exists():
        print(f"firmware/platformio.ini not found next to {Path(__file__).name}")
        return 1

    use_cli = args.cli or args.list or args.build_only or args.port or args.monitor
    if not use_cli:
        try:
            import tkinter
        except ImportError:
            use_cli = True

    if use_cli:
        return run_cli(args)

    ensure_dependencies()
    return run_gui()


if __name__ == "__main__":
    sys.exit(main())
