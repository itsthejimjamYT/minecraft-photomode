package com.itsthejimjam.photomode.testagent;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Release-jar smoke tests (tools/prodtest.sh, agent argument "hide"): the game runs with only the released mod, so no
 * test mixin hides its window. Here GLFW itself is changed as LWJGL loads it, whatever the loader or the game's names:
 * every window is made hidden, unfocused and far off-screen, and the calls that would show, focus, flash, iconify,
 * restore or maximize a window do nothing. Never used by the normal test runs (their test mixins do this).
 */
final class HideWindows {
	static final String GLFW = "org/lwjgl/glfw/GLFW";
	private static final int GLFW_FOCUSED = 0x20001, GLFW_VISIBLE = 0x20004, GLFW_FOCUS_ON_SHOW = 0x2000C;
	private static final java.util.Set<String> NO_OPS = java.util.Set.of("glfwShowWindow", "glfwFocusWindow",
			"glfwRequestWindowAttention", "glfwIconifyWindow", "glfwRestoreWindow", "glfwMaximizeWindow");

	private HideWindows() {
	}

	static final String TINYFD = "org/lwjgl/util/tinyfd/TinyFileDialogs";

	/** LWJGL's native message boxes and file dialogs (tinyfd_*): each answers at once as if cancelled, nothing opens. */
	static byte[] rewriteTinyfd(byte[] bytes) {
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exc) {
				MethodVisitor mv = super.visitMethod(access, name, desc, sig, exc);
				if (!(name.startsWith("tinyfd_") || name.startsWith("ntinyfd_")) || (access & Opcodes.ACC_NATIVE) != 0) {
					return mv;
				}
				return new MethodVisitor(Opcodes.ASM9, mv) {
					@Override
					public void visitCode() {
						super.visitCode();
						switch (org.objectweb.asm.Type.getReturnType(desc).getSort()) {
							case org.objectweb.asm.Type.VOID -> super.visitInsn(Opcodes.RETURN);
							case org.objectweb.asm.Type.LONG -> { super.visitInsn(Opcodes.LCONST_0); super.visitInsn(Opcodes.LRETURN); }
							case org.objectweb.asm.Type.FLOAT -> { super.visitInsn(Opcodes.FCONST_0); super.visitInsn(Opcodes.FRETURN); }
							case org.objectweb.asm.Type.DOUBLE -> { super.visitInsn(Opcodes.DCONST_0); super.visitInsn(Opcodes.DRETURN); }
							case org.objectweb.asm.Type.OBJECT, org.objectweb.asm.Type.ARRAY -> { super.visitInsn(Opcodes.ACONST_NULL); super.visitInsn(Opcodes.ARETURN); }
							default -> { super.visitInsn(Opcodes.ICONST_0); super.visitInsn(Opcodes.IRETURN); }
						}
					}
				};
			}
		}, 0);
		System.out.println("[pmtest-agent] tinyfd dialogs kept shut");
		return writer.toByteArray();
	}

	static byte[] rewrite(byte[] bytes) {
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exc) {
				MethodVisitor mv = super.visitMethod(access, name, desc, sig, exc);
				if (NO_OPS.contains(name) && desc.equals("(J)V")) {
					return new MethodVisitor(Opcodes.ASM9, mv) {
						@Override
						public void visitCode() {
							super.visitCode();
							super.visitInsn(Opcodes.RETURN);   // the original body follows, never reached
						}
					};
				}
				if (name.equals("glfwCreateWindow") && desc.endsWith(")J")) {
					return new MethodVisitor(Opcodes.ASM9, mv) {
						@Override
						public void visitCode() {
							super.visitCode();
							hint(GLFW_VISIBLE);
							hint(GLFW_FOCUSED);
							hint(GLFW_FOCUS_ON_SHOW);
						}

						private void hint(int which) {
							super.visitLdcInsn(which);
							super.visitInsn(Opcodes.ICONST_0);
							super.visitMethodInsn(Opcodes.INVOKESTATIC, GLFW, "glfwWindowHint", "(II)V", false);
						}

						@Override
						public void visitInsn(int opcode) {
							if (opcode == Opcodes.LRETURN) {   // the new window's handle: moved far off-screen
								super.visitInsn(Opcodes.DUP2);
								super.visitLdcInsn(-20000);
								super.visitLdcInsn(-20000);
								super.visitMethodInsn(Opcodes.INVOKESTATIC, GLFW, "glfwSetWindowPos", "(JII)V", false);
							}
							super.visitInsn(opcode);
						}
					};
				}
				return mv;
			}
		}, 0);
		System.out.println("[pmtest-agent] GLFW windows kept hidden");
		return writer.toByteArray();
	}
}
