#include <cerrno>
#include <cstddef>
#include <cstring>
#include <sys/select.h>

extern "C" {

char *__strchr_chk(const char *value, int needle, size_t) {
    return const_cast<char *>(std::strchr(value, needle));
}

size_t __strlen_chk(const char *value, size_t) {
    return std::strlen(value);
}

char *__strncpy_chk2(char *destination, const char *source, size_t count, size_t) {
    return std::strncpy(destination, source, count);
}

int *__errno(void) {
    return &errno;
}

void __FD_SET_chk(int descriptor, fd_set *set, size_t) {
    FD_SET(descriptor, set);
}

int __FD_ISSET_chk(int descriptor, const fd_set *set, size_t) {
    return FD_ISSET(descriptor, set);
}

}  // extern "C"
