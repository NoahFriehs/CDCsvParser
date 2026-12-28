// CDCsvParser.exe: starts the Java that lies beside it with the app's jars, hands over its arguments
// and ends with its exit code.
#include <windows.h>

#include <string>

namespace {

//! One argument as Windows splits a command line: quoted, a backslash before a quote doubled.
std::wstring quoted(const std::wstring &arg) {
    std::wstring out = L"\"";
    size_t slashes = 0;
    for (const wchar_t c: arg) {
        if (c == L'\\') {
            slashes++;
            continue;
        }
        out.append(c == L'"' ? slashes * 2 + 1 : slashes, L'\\');
        slashes = 0;
        out += c;
    }
    return out.append(slashes * 2, L'\\') + L"\"";
}

std::wstring ownFolder() {
    std::wstring path(32768, L'\0');
    path.resize(GetModuleFileNameW(nullptr, path.data(), static_cast<DWORD>(path.size())));
    return path.substr(0, path.find_last_of(L'\\'));
}

} // namespace

int WINAPI wWinMain(HINSTANCE, HINSTANCE, PWSTR arguments, int) {
    const std::wstring folder = ownFolder();
    const std::wstring java = folder + L"\\runtime\\bin\\javaw.exe";
    std::wstring command = quoted(java) + L" " + quoted(L"-Dcompose.application.resources.dir=" + folder + L"\\app\\resources") +
                           L" -Dcompose.application.configure.swing.globals=true -cp " + quoted(folder + L"\\app\\*") +
                           L" at.msd.friehs_bicha.cdcsvparser.desktop.MainKt " + arguments;
    STARTUPINFOW start{};
    start.cb = sizeof start;
    PROCESS_INFORMATION process{};
    if (!CreateProcessW(java.c_str(), command.data(), nullptr, nullptr, FALSE, 0, nullptr, nullptr, &start, &process)) {
        MessageBoxW(nullptr, (L"Not found or not startable:\n" + java).c_str(), L"CDCsvParser", MB_ICONERROR);
        return 1;
    }
    // The window may come to the front: the new process's, or that of the one already running, which it knocks at.
    AllowSetForegroundWindow(ASFW_ANY);
    WaitForSingleObject(process.hProcess, INFINITE);
    DWORD code = 1;
    GetExitCodeProcess(process.hProcess, &code);
    return static_cast<int>(code);
}
