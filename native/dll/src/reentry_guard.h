#pragma once

#include <windows.h>

namespace openzen::reentry {

enum : int { kSlotWmi = 0, kSlotJvmti = 1, kSlotCount = 4 };

inline const DWORD* slots() {
    static const DWORD table[kSlotCount] = { TlsAlloc(), TlsAlloc(), TlsAlloc(), TlsAlloc() };
    return table;
}

inline bool enter(int id) {
    const DWORD index = slots()[id];
    if (index == TLS_OUT_OF_INDEXES) return false;
    if (TlsGetValue(index) != nullptr) return false;
    TlsSetValue(index, reinterpret_cast<void*>(1));
    return true;
}

inline void leave(int id) {
    const DWORD index = slots()[id];
    if (index != TLS_OUT_OF_INDEXES) TlsSetValue(index, nullptr);
}

inline bool inside(int id) {
    const DWORD index = slots()[id];
    return index != TLS_OUT_OF_INDEXES && TlsGetValue(index) != nullptr;
}

}
