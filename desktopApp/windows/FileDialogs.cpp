// The file dialogs of today's Windows (IFileOpenDialog, IFileSaveDialog): Java's own FileDialog
// still opens the one from before Vista.
#include <jni.h>

#include <windows.h>
#include <shobjidl.h>

#include <string>
#include <vector>

namespace {

//! Releases a COM object at the end of the scope.
template<typename T>
struct Held {
    T *it = nullptr;
    ~Held() { if (it) it->Release(); }
    T *operator->() const { return it; }
};

HRESULT addPath(IShellItem *item, std::vector<std::wstring> &paths) {
    PWSTR path = nullptr;
    const HRESULT r = item->GetDisplayName(SIGDN_FILESYSPATH, &path);
    if (SUCCEEDED(r)) paths.emplace_back(path);
    CoTaskMemFree(path);
    return r;
}

HRESULT open(HWND owner, std::vector<std::wstring> &paths) {
    Held<IFileOpenDialog> dialog;
    HRESULT r = CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&dialog.it));
    FILEOPENDIALOGOPTIONS options = 0;
    if (SUCCEEDED(r)) r = dialog->GetOptions(&options);
    if (SUCCEEDED(r)) r = dialog->SetOptions(options | FOS_ALLOWMULTISELECT | FOS_FORCEFILESYSTEM | FOS_FILEMUSTEXIST);
    if (SUCCEEDED(r)) r = dialog->Show(owner);
    Held<IShellItemArray> items;
    if (SUCCEEDED(r)) r = dialog->GetResults(&items.it);
    DWORD count = 0;
    if (SUCCEEDED(r)) r = items->GetCount(&count);
    for (DWORD i = 0; SUCCEEDED(r) && i < count; ++i) {
        Held<IShellItem> item;
        r = items->GetItemAt(i, &item.it);
        if (SUCCEEDED(r)) r = addPath(item.it, paths);
    }
    return r;
}

HRESULT save(HWND owner, const std::wstring &name, std::vector<std::wstring> &paths) {
    Held<IFileSaveDialog> dialog;
    HRESULT r = CoCreateInstance(CLSID_FileSaveDialog, nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&dialog.it));
    FILEOPENDIALOGOPTIONS options = 0;
    if (SUCCEEDED(r)) r = dialog->GetOptions(&options);
    if (SUCCEEDED(r)) r = dialog->SetOptions(options | FOS_OVERWRITEPROMPT | FOS_FORCEFILESYSTEM);
    if (SUCCEEDED(r)) r = dialog->SetFileName(name.c_str());
    // A name typed without an ending gets the suggested one.
    const size_t dot = name.rfind(L'.');
    if (SUCCEEDED(r) && dot != std::wstring::npos) r = dialog->SetDefaultExtension(name.c_str() + dot + 1);
    if (SUCCEEDED(r)) r = dialog->Show(owner);
    Held<IShellItem> item;
    if (SUCCEEDED(r)) r = dialog->GetResult(&item.it);
    if (SUCCEEDED(r)) r = addPath(item.it, paths);
    return r;
}

} // namespace

//! The chosen paths, none = cancelled, null = the dialog did not work. [suggested] null = open files, else save under that name.
//! On a thread of its own: it blocks, and the thread becomes a COM apartment.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_at_msd_friehs_1bicha_cdcsvparser_ui_platform_WindowsFileDialog_nativeShow(JNIEnv *env, jobject, jlong owner, jstring suggested) {
    std::wstring name;
    if (suggested != nullptr) {
        const jchar *chars = env->GetStringChars(suggested, nullptr);
        if (chars == nullptr) return nullptr;
        name.assign(reinterpret_cast<const wchar_t *>(chars), env->GetStringLength(suggested));
        env->ReleaseStringChars(suggested, chars);
    }
    const HRESULT started = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
    if (FAILED(started)) return nullptr;
    std::vector<std::wstring> paths;
    const HWND window = reinterpret_cast<HWND>(static_cast<INT_PTR>(owner));
    const HRESULT r = suggested == nullptr ? open(window, paths) : save(window, name, paths);
    CoUninitialize();
    if (r == HRESULT_FROM_WIN32(ERROR_CANCELLED)) paths.clear();
    else if (FAILED(r)) return nullptr;
    const jclass text = env->FindClass("java/lang/String");
    if (text == nullptr) return nullptr;
    const jobjectArray out = env->NewObjectArray(static_cast<jsize>(paths.size()), text, nullptr);
    for (size_t i = 0; out != nullptr && i < paths.size(); ++i) {
        const jstring path = env->NewString(reinterpret_cast<const jchar *>(paths[i].data()), static_cast<jsize>(paths[i].size()));
        if (path == nullptr) return nullptr;
        env->SetObjectArrayElement(out, static_cast<jsize>(i), path);
        env->DeleteLocalRef(path);
    }
    return out;
}
