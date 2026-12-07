#define UNICODE
#define _UNICODE
#include <windows.h>
#include <wchar.h>

int WINAPI wWinMain(HINSTANCE hInst, HINSTANCE hPrev, PWSTR cmdLine, int nCmdShow) {
    (void)hInst;
    (void)hPrev;
    (void)cmdLine;
    (void)nCmdShow;

    wchar_t exePath[MAX_PATH];
    DWORD len = GetModuleFileNameW(NULL, exePath, MAX_PATH);
    if (len == 0 || len >= MAX_PATH) {
        MessageBoxW(NULL, L"Unable to determine application directory.", L"Pro Libertate Games", MB_ICONERROR | MB_OK);
        return 1;
    }

    wchar_t *lastSlash = wcsrchr(exePath, L'\\');
    if (lastSlash != NULL) {
        *lastSlash = L'\0';
    }

    wchar_t javaExe[MAX_PATH];
    wchar_t cmdBuf[4096];
    _snwprintf(javaExe, MAX_PATH, L"%ls\\runtime\\bin\\javaw.exe", exePath);
    javaExe[MAX_PATH - 1] = L'\0';

    _snwprintf(
        cmdBuf,
        4096,
        L"\"%ls\" -Xmx512m -cp \"%ls\\app\\*\" org.prolibertate.games.desktop.MainKt",
        javaExe,
        exePath
    );
    cmdBuf[4095] = L'\0';

    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    ZeroMemory(&pi, sizeof(pi));
    si.cb = sizeof(si);

    if (!CreateProcessW(javaExe, cmdBuf, NULL, NULL, FALSE, 0, NULL, exePath, &si, &pi)) {
        MessageBoxW(
            NULL,
            L"Failed to launch Pro Libertate Games.\nEnsure the 'runtime' and 'app' folders are next to this executable.",
            L"Pro Libertate Games",
            MB_ICONERROR | MB_OK
        );
        return 1;
    }

    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);
    return 0;
}
