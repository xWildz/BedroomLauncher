MEMORY
{
  rom (rx) : ORIGIN = 0x08000000, LENGTH = 1M
  iw (rwx) : ORIGIN = 0x03000000, LENGTH = 30K
  ew (rw)  : ORIGIN = 0x02000000, LENGTH = 256K
}
SECTIONS
{
  .text : { KEEP(*(.start)) *(.text*) *(.rodata*) . = ALIGN(4); } > rom
  .data : { __data = .; *(.data*) . = ALIGN(4); __edata = .; } > iw AT> rom
  __ldata = LOADADDR(.data);
  .bss : { __bss = .; *(.bss*) *(COMMON) . = ALIGN(4); __ebss = .; } > iw
  .ewram (NOLOAD) : { __ew = .; *(.ewram*) . = ALIGN(4); __eew = .; } > ew
}
