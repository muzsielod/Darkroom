#pragma once
#include <stddef.h>
#include <sys/types.h>

// Old Android NDK headers (API < 21) do not declare swab().
static inline void swab(const void *from, void *to, ssize_t n) {
    const unsigned char *s = (const unsigned char *) from;
    unsigned char *d = (unsigned char *) to;
    for (ssize_t i = 0; i + 1 < n; i += 2) {
        unsigned char a = s[i], b = s[i + 1];
        d[i] = b;
        d[i + 1] = a;
    }
}
