package app.kusabi.patches.line.privacy

import app.kusabi.patches.line.branchTargetIndex
import app.kusabi.patches.line.code
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import kotlin.test.Test
import kotlin.test.assertEquals

class PrivacyBytecodeTest {
    @Test
    fun `sender check preserves branch targets and returns true only for other messages`() {
        val transaction = method("Ltest/Transaction;", "Ljava/lang/Object;", 4, """
            invoke-interface {v0, v1, v2}, Ltest/Store;->delete(Ljava/lang/String;Ljava/lang/String;)V
            iget-boolean v2, p0, Ltest/Transaction;->enabled:Z
            if-eqz v2, :unknown
            if-eqz v0, :unknown
            if-eqz v1, :others
            new-instance v0, Ltest/Mine;
            invoke-direct {v0}, Ltest/Mine;-><init>()V
            return-object v0
            :others
            new-instance v0, Ltest/Others;
            invoke-direct {v0}, Ltest/Others;-><init>()V
            return-object v0
            :unknown
            return-object v0
        """.trimIndent())

        val check = transaction.copyOpenChatSenderCheck("Ltest/Mine;", "Ltest/Others;")
        val code = check.code
        assertEquals("Z", check.returnType)
        assertEquals(Opcode.INVOKE_INTERFACE, transaction.code.first().opcode)
        assertEquals(Opcode.NOP, code[0].opcode)
        assertEquals(Opcode.NOP, code[2].opcode)
        for ((index, expected) in listOf(5 to 0, code[4].branchTargetIndex() to 1, code[3].branchTargetIndex() to 0)) {
            assertEquals(Opcode.CONST_4, code[index].opcode)
            assertEquals(expected, (code[index] as NarrowLiteralInstruction).narrowLiteral)
            assertEquals(Opcode.RETURN, code[index + 1].opcode)
        }
        assertEquals(0, code.count { it.opcode == Opcode.RETURN_OBJECT })
    }

    @Test
    fun `notification reply jumps to cleanup after both read branches`() {
        val outer = "Ljp/naver/line/android/access/remote/LineAccessServiceForNotification"
        val reply = "${outer}\$Reply;"
        val method = method(reply, "V", 3, """
            const-string v0, "chat"
            invoke-static {v0}, Lcom/linecorp/square/chat/SquareChatUtils;->category(Ljava/lang/String;)Lcom/linecorp/square/chat/SquareChatCategory;
            move-result-object v1
            iget-object p0, p0, $reply->service:$outer;
            if-eqz v1, :regular
            invoke-static {}, Ltest/Receipts;->openChat()V
            goto :cleanup
            :regular
            invoke-static {}, Ltest/Receipts;->regular()V
            :cleanup
            iget-object v0, p0, $outer;->notifications:Ljava/lang/Object;
            return-void
        """.trimIndent())

        method.skipReadOnNotificationReply()
        val code = method.code
        assertEquals(Opcode.GOTO_32, code[4].opcode)
        assertEquals(Opcode.IF_EQZ, code[5].opcode)
        assertEquals(Opcode.IGET_OBJECT, code[code[4].branchTargetIndex()].opcode)
    }

    private fun method(owner: String, result: String, registers: Int, body: String) = MutableMethod(
        ImmutableMethod(
            owner, "testMethod", emptyList(), result, AccessFlags.PUBLIC.value, null, null,
            ImmutableMethodImplementation(registers, emptyList(), emptyList(), emptyList()),
        ),
    ).apply { addInstructions(0, body) }
}
