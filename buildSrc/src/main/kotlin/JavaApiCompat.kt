import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

/**
 * JGit 6 مبنية لـ Java 11 وتستدعي دوال من Java 9+ لا توجد في Android قبل الإصدار 13
 * (مثل InputStream.readAllBytes/readNBytes). D8 يعالج بعضها تلقائياً لكن ليس هذه،
 * فنعيد توجيه استدعاءاتها داخل أصناف JGit فقط إلى دوال بديلة في JavaCompat.
 */
abstract class JavaApiCompatFactory : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
        object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String?, descriptor: String?, signature: String?, exceptions: Array<out String>?): MethodVisitor {
                val mv = super.visitMethod(access, name, descriptor, signature, exceptions)
                return object : MethodVisitor(Opcodes.ASM9, mv) {
                    override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
                        if (opcode == Opcodes.INVOKESPECIAL && owner == "java/lang/IndexOutOfBoundsException" && name == "<init>" && descriptor == "(I)V") {
                            // new IndexOutOfBoundsException(int) من Java 9: نحوّل الرقم إلى نص ونستدعي المُنشئ النصي
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/String", "valueOf", "(I)Ljava/lang/String;", false)
                            super.visitMethodInsn(opcode, owner, name, "(Ljava/lang/String;)V", false)
                            return
                        }
                        val target = rewrite(opcode, owner, name, descriptor)
                        if (target != null) super.visitMethodInsn(Opcodes.INVOKESTATIC, COMPAT, name, target, false)
                        else super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                    }
                }
            }
        }

    override fun isInstrumentable(classData: ClassData): Boolean = classData.className.startsWith("org.eclipse.jgit.")

    private companion object {
        const val COMPAT = "io/github/ehabshweiki/docsreader/core/JavaCompat"
        const val IS = "Ljava/io/InputStream;"

        fun rewrite(opcode: Int, owner: String, name: String, desc: String): String? = when {
            // دوال مثيل على أي InputStream: يصبح المستقبِل أول معامل للدالة الثابتة
            opcode == Opcodes.INVOKEVIRTUAL && name == "readAllBytes" && desc == "()[B" -> "($IS)[B"
            opcode == Opcodes.INVOKEVIRTUAL && name == "readNBytes" && desc == "(I)[B" -> "(${IS}I)[B"
            opcode == Opcodes.INVOKEVIRTUAL && name == "readNBytes" && desc == "([BII)I" -> "($IS[BII)I"
            opcode == Opcodes.INVOKEVIRTUAL && name == "transferTo" && desc == "(Ljava/io/OutputStream;)J" -> "(${IS}Ljava/io/OutputStream;)J"
            opcode == Opcodes.INVOKESTATIC && owner == "java/io/InputStream" && name == "nullInputStream" -> desc
            opcode == Opcodes.INVOKESTATIC && owner == "java/io/OutputStream" && name == "nullOutputStream" -> desc
            opcode == Opcodes.INVOKESTATIC && owner == "java/util/Arrays" && name == "equals" && desc == "([BII[BII)Z" -> desc
            else -> null
        }
    }
}
