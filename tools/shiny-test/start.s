.section .start,"ax"
.arm
.global _start
_start: b go
.space 0xB0-4
.byte 0x30,0x31,0x96,0
.space 0xC0-0xB4
go: ldr sp,=0x03007F00
 ldr r0,=__data
 ldr r1,=__ldata
 ldr r2,=__edata
1: cmp r0,r2
 ldrlo r3,[r1],#4
 strlo r3,[r0],#4
 blo 1b
 mov r3,#0
 ldr r0,=__bss
 ldr r2,=__ebss
2: cmp r0,r2
 strlo r3,[r0],#4
 blo 2b
 ldr r0,=__ew
 ldr r2,=__eew
3: cmp r0,r2
 strlo r3,[r0],#4
 blo 3b
 ldr r0,=main
 bx r0
.pool
