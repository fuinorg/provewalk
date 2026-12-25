/* Loaded with LD_PRELOAD into the shipped window, for a recording or a measurement alone, never shipped: answers the
 * place of the top of Flutter's accessibility tree itself, where ATK would ask over D-Bus the very thread that waits.
 * Places are then relative to the Flutter view. */
#define _GNU_SOURCE
#include <dlfcn.h>
typedef void (*extents)(void*, int*, int*, int*, int*, int);
extern unsigned long atk_plug_get_type(void);
extern int g_type_check_instance_is_a(void*, unsigned long);
void atk_component_get_extents(void* c, int* x, int* y, int* w, int* h, int kind) {
  if (c && g_type_check_instance_is_a(c, atk_plug_get_type())) {
    if (x) *x = 0;
    if (y) *y = 0;
    if (w) *w = 0;
    if (h) *h = 0;
    return;
  }
  static extents real;
  if (!real) real = (extents)dlsym(RTLD_NEXT, "atk_component_get_extents");
  real(c, x, y, w, h, kind);
}
