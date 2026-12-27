// Small JNI helper for the KromaReverse auto-update system.
//
// Responsibilities (deliberately kept out of Rust):
// - Report the compile-time ABI tag of the loaded native helper.
// - Check free storage space before downloading an update (statvfs).
// - Cheaply validate that a file is a ZIP/APK container with required entries
//   by reading the ZIP End-Of-Central-Directory and central directory.
//
// Hashing, integrity verification, and metadata signing checks live in Rust/Kotlin.

#include <jni.h>

#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <sys/statvfs.h>
#include <vector>

namespace {

constexpr uint32_t kEocdSignature = 0x06054b50u;
constexpr uint32_t kCentralDirSignature = 0x02014b50u;
constexpr size_t kEocdMinSize = 22;
constexpr size_t kMaxEocdSearch = 22 + 0xFFFF;
constexpr size_t kMaxCentralDirEntries = 200000;

std::string jstringToUtf8(JNIEnv* env, jstring value) {
    if (value == nullptr) {
        return {};
    }
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) {
        return {};
    }
    std::string out(chars);
    env->ReleaseStringUTFChars(value, chars);
    return out;
}

uint16_t readLe16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

uint32_t readLe32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}

// Returns true when the file looks like a ZIP/APK and contains every required entry.
// Unknown/unreadable files and truncated archives return false.
bool hasRequiredZipEntries(const std::string& path, const std::vector<std::string>& required) {
    FILE* file = std::fopen(path.c_str(), "rb");
    if (file == nullptr) {
        return false;
    }

    bool ok = false;
    std::vector<uint8_t> tail;
    std::vector<uint8_t> header;
    std::vector<uint8_t> found;
    do {
        if (std::fseek(file, 0, SEEK_END) != 0) {
            break;
        }
        const long fileSize = std::ftell(file);
        if (fileSize < static_cast<long>(kEocdMinSize)) {
            break;
        }

        const size_t searchLen = static_cast<size_t>(
            fileSize < static_cast<long>(kMaxEocdSearch) ? fileSize : static_cast<long>(kMaxEocdSearch));
        const long tailStart = fileSize - static_cast<long>(searchLen);
        if (std::fseek(file, tailStart, SEEK_SET) != 0) {
            break;
        }
        tail.resize(searchLen);
        if (std::fread(tail.data(), 1, searchLen, file) != searchLen) {
            break;
        }

        size_t eocdPos = tail.size();
        for (size_t i = tail.size() - kEocdMinSize + 1; i-- > 0;) {
            if (readLe32(tail.data() + i) == kEocdSignature) {
                eocdPos = i;
                break;
            }
        }
        if (eocdPos == tail.size()) {
            break;
        }

        const uint8_t* eocd = tail.data() + eocdPos;
        const uint32_t entryCount = readLe16(eocd + 10);
        const uint32_t centralDirSize = readLe32(eocd + 12);
        const uint32_t centralDirOffset = readLe32(eocd + 16);

        // ZIP64 sentinel: skip deep validation but accept a structurally valid EOCD.
        if (entryCount == 0xFFFFu || centralDirSize == 0xFFFFFFFFu || centralDirOffset == 0xFFFFFFFFu) {
            ok = true;
            break;
        }
        const uint64_t centralDirEnd =
            static_cast<uint64_t>(centralDirOffset) + static_cast<uint64_t>(centralDirSize);
        if (centralDirEnd > static_cast<uint64_t>(fileSize) || entryCount > kMaxCentralDirEntries) {
            break;
        }

        found.assign(required.size(), 0);
        uint64_t pos = centralDirOffset;
        bool malformed = false;
        header.resize(46);
        for (uint32_t i = 0; i < entryCount; ++i) {
            if (std::fseek(file, static_cast<long>(pos), SEEK_SET) != 0) {
                malformed = true;
                break;
            }
            if (std::fread(header.data(), 1, header.size(), file) != header.size()) {
                malformed = true;
                break;
            }
            if (readLe32(header.data()) != kCentralDirSignature) {
                malformed = true;
                break;
            }
            const uint16_t nameLen = readLe16(header.data() + 28);
            const uint16_t extraLen = readLe16(header.data() + 30);
            const uint16_t commentLen = readLe16(header.data() + 32);
            const uint64_t nameStart = pos + 46;
            const uint64_t next = nameStart + nameLen + extraLen + commentLen;
            if (next > static_cast<uint64_t>(fileSize)) {
                malformed = true;
                break;
            }
            if (nameLen > 0 && !required.empty()) {
                std::string name(nameLen, '\0');
                if (std::fread(&name[0], 1, nameLen, file) != nameLen) {
                    malformed = true;
                    break;
                }
                for (size_t r = 0; r < required.size(); ++r) {
                    if (!found[r] && name == required[r]) {
                        found[r] = 1;
                    }
                }
            }
            pos = next;
        }
        if (malformed) {
            break;
        }
        bool allFound = true;
        for (uint8_t flag : found) {
            if (!flag) {
                allFound = false;
                break;
            }
        }
        ok = allFound;
    } while (false);

    std::fclose(file);
    return ok;
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_update_NativeUpdateHelper_nativeAbiTag(JNIEnv* env, jclass /*clazz*/) {
#if defined(__aarch64__)
    const char* tag = "arm64-v8a";
#elif defined(__arm__)
    const char* tag = "armeabi-v7a";
#elif defined(__x86_64__)
    const char* tag = "x86_64";
#elif defined(__i386__)
    const char* tag = "x86";
#else
    const char* tag = "unknown";
#endif
    return env->NewStringUTF(tag);
}

JNIEXPORT jlong JNICALL
Java_com_example_update_NativeUpdateHelper_nativeAvailableBytes(JNIEnv* env, jclass /*clazz*/, jstring path) {
    const std::string dir = jstringToUtf8(env, path);
    if (dir.empty()) {
        return -1;
    }
    struct statvfs info {};
    if (statvfs(dir.c_str(), &info) != 0) {
        return -1;
    }
    const uint64_t blockSize = info.f_frsize > 0 ? static_cast<uint64_t>(info.f_frsize)
                                                 : static_cast<uint64_t>(info.f_bsize);
    const uint64_t bytes = static_cast<uint64_t>(info.f_bavail) * blockSize;
    constexpr uint64_t kMaxJlong = 0x7FFFFFFFFFFFFFFFull;
    return static_cast<jlong>(bytes > kMaxJlong ? kMaxJlong : bytes);
}

JNIEXPORT jboolean JNICALL
Java_com_example_update_NativeUpdateHelper_nativeHasZipEntries(JNIEnv* env, jclass /*clazz*/,
                                                               jstring path, jobjectArray names) {
    if (path == nullptr || names == nullptr) {
        return JNI_FALSE;
    }
    const std::string filePath = jstringToUtf8(env, path);
    if (filePath.empty()) {
        return JNI_FALSE;
    }
    const jsize count = env->GetArrayLength(names);
    if (count <= 0 || count > 64) {
        return JNI_FALSE;
    }
    std::vector<std::string> required;
    required.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto element = static_cast<jstring>(env->GetObjectArrayElement(names, i));
        if (element == nullptr) {
            return JNI_FALSE;
        }
        required.push_back(jstringToUtf8(env, element));
        env->DeleteLocalRef(element);
    }
    return hasRequiredZipEntries(filePath, required) ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
