# Checking the AArch64 code of the 64-bit pair ops on a PC (0.68.4)

`patches/fm1-emu-zzz-inline-pair.patch` makes the JITs compile route 21's product, multiply-accumulate and pair
shifts inline. The x86-64 version is tested end to end by fm1-core's tests
(`compiled_pair_ops_match_interpreter_with_inline_pair`). The AArch64 version (the phone's) cannot run on a PC,
so its instruction sequence (`Asm::pair21` in jit_a64.rs) was checked under qemu:

1. `gen_test.rs.txt`: a test put into fm1-core's `jit.rs` tests (with the path of `jit_a64.rs` set) writes
   `cases.bin`: for 208 route-21 words, the AArch64 code of `pair21` (between `mov wN, wN` and `ret`) and 200
   inputs each with the executor's result (`exec_fast`, the reference).
   `cargo test --release -p fm1-core gen_a64_pair_cases -- --ignored`
2. `harness.c` runs each code on its inputs (upper halves of the registers filled with garbage) and compares:
   `aarch64-linux-gnu-gcc -O1 -static -o h harness.c && qemu-aarch64 ./h cases.bin`

Result (3 Dec 2026): 44,800 cases, 0 wrong (a deliberate mistake in `pair21` gave 3,112 wrong).
What this does not check: the glue in jit.rs (`ld_reg` into w1-w4, `st_reg` of the halves), the same pattern as
the other inline ops; only the phone runs it.
