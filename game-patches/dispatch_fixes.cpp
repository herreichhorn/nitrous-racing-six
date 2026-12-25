// Two functions of the game (sub_8217C938, sub_8217D288) end by jumping through a
// table of FUNCTION POINTERS in .data (0x8236D1B0 / 0x8236D1E8): an indirect tail
// call. Because each table happens to contain a pointer back to the function
// itself, the analyser mistakes it for a switch jump table and emits a switch that
// traps (first Windows run died here with STATUS_ILLEGAL_INSTRUCTION in
// sub_8217D288).
//
// The manifest puts this call in front of each of the two jumps and returns after
// it, so the bogus switch is never reached. Nothing of the game is in this file.
//
// tools/find_dispatch_tables.py lists every table-dispatch site so this can be
// re-checked if the manifest changes.

#include <rex/hook.h>
#include <rex/system/kernel_state.h>
#include <rex/system/thread_state.h>

#include "generated/default/rr6_recomp_init.h"

void RR6_TableCall(PPCRegister& target) {
	PPCContext& ctx = *rex::runtime::current_ppc_context();
	uint8_t* base = rex::system::kernel_memory()->virtual_membase();
	REX_CALL_INDIRECT_FUNC(target.u32);
}
