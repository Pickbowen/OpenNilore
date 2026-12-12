#pragma once

#include <windows.h>

#include <string>

namespace loader {

std::wstring inject_via_loadlibrary(unsigned long pid, const void* dll_bytes, size_t dll_size);

bool module_loaded_in(DWORD pid, const wchar_t* name);

}
