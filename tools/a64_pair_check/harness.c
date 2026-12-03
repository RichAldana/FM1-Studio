#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
typedef uint64_t (*fn)(uint64_t, uint64_t, uint64_t, uint64_t, uint64_t);
int main(int c, char **v) {
  FILE *f = fopen(v[1], "rb"); fseek(f, 0, SEEK_END); long n = ftell(f); rewind(f);
  uint8_t *b = malloc(n); fread(b, 1, n, f); uint8_t *p = b;
  #define U32() ({ uint32_t x; memcpy(&x, p, 4); p += 4; x; })
  uint32_t ncase = U32(); long bad = 0, total = 0;
  void *mem = mmap(0, 1 << 16, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
  for (uint32_t i = 0; i < ncase; i++) {
    uint32_t raw = U32(), len = U32();
    memcpy(mem, p, len * 4); p += len * 4;
    __builtin___clear_cache((char *)mem, (char *)mem + len * 4);
    uint32_t nv = U32();
    for (uint32_t k = 0; k < nv; k++) {
      uint32_t a = U32(), bb = U32(), cc = U32(), d = U32(); uint64_t e; memcpy(&e, p, 8); p += 8;
      /* garbage in the upper halves: the code must zero-extend as `mov w` does */
      uint64_t g = 0xa5a5a5a500000000ull;
      uint64_t r = ((fn)mem)(0x1111, g | a, g | bb, g | cc, g | d);
      total++;
      if (r != e) { if (bad < 10) printf("raw %08x in %08x %08x %08x %08x: got %016llx want %016llx\n", raw, a, bb, cc, d, (unsigned long long)r, (unsigned long long)e); bad++; }
    }
  }
  printf("%ld cases, %ld wrong\n", total, bad);
  return bad != 0;
}
