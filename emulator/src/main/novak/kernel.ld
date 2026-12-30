OUTPUT_FORMAT(elf32-i386)
SECTIONS {
    . = 0x100000;
    .text : { *entry.o(.text) *(.text .text.*) }
    .rodata : { *(.rodata .rodata.*) }
    .data : { *(.data .data.*) }
    bss_start = .;
    .bss : { *(.bss .bss.* COMMON) }
    bss_end = .;
    kernel_end = ALIGN(4096);
    /DISCARD/ : { *(.note.* .comment .eh_frame) }
}
