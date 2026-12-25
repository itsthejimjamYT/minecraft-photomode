package com.itsthejimjam.photomode.testagent;

import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * For {@link LivePlay}: GLFW (already made to keep its windows hidden by {@link HideWindows}) also hands over the
 * game's input callbacks, lets commands in where it polls, answers key and mouse button questions with the pretended
 * state, keeps the clipboard to itself (never the real one) and never goes full screen on a real monitor.
 */
final class LiveWindow {
	private static final Set<String> CALLBACKS = Set.of("CursorPos", "MouseButton", "Scroll", "Key", "Char", "CharMods", "Focus",
			"WindowFocus");

	private LiveWindow() {
	}

	private static void hook(MethodVisitor mv, String name, String type) {
		mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/System", "getProperties", "()Ljava/util/Properties;", false);
		mv.visitLdcInsn("pmlive." + name);
		mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/Properties", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
		mv.visitTypeInsn(Opcodes.CHECKCAST, type);
	}

	static byte[] rewrite(byte[] bytes) {
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exc) {
				MethodVisitor mv = super.visitMethod(access, name, desc, sig, exc);
				if (name.equals("glfwPollEvents") || name.startsWith("glfwWaitEvents") || name.equals("glfwSwapBuffers")) {
					return atStart(mv, m -> {
						hook(m, name.equals("glfwSwapBuffers") ? "swap" : "poll", "java/lang/Runnable");
						m.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/lang/Runnable", "run", "()V", true);
					});
				}
				if ((name.equals("glfwGetKey") || name.equals("glfwGetMouseButton")) && desc.equals("(JI)I")) {
					mv.visitCode();
					hook(mv, name.equals("glfwGetKey") ? "key" : "button", "java/util/function/LongBinaryOperator");
					mv.visitVarInsn(Opcodes.LLOAD, 0);
					mv.visitVarInsn(Opcodes.ILOAD, 2);
					mv.visitInsn(Opcodes.I2L);
					mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/LongBinaryOperator", "applyAsLong", "(JJ)J", true);
					mv.visitInsn(Opcodes.L2I);
					mv.visitInsn(Opcodes.IRETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if (name.equals("glfwGetClipboardString") && desc.endsWith(")Ljava/lang/String;")) {
					mv.visitCode();
					hook(mv, "getclip", "java/util/function/Supplier");
					mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/Supplier", "get", "()Ljava/lang/Object;", true);
					mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/String");
					mv.visitInsn(Opcodes.ARETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if (name.equals("glfwSetClipboardString")) {
					mv.visitCode();
					if (desc.equals("(JLjava/lang/CharSequence;)V")) {
						hook(mv, "setclip", "java/util/function/Consumer");
						mv.visitVarInsn(Opcodes.ALOAD, 2);
						mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/Consumer", "accept", "(Ljava/lang/Object;)V", true);
					}
					mv.visitInsn(Opcodes.RETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if (name.equals("glfwSetWindowMonitor") && desc.equals("(JJIIIII)V")) {
					return atStart(mv, m -> {
						m.visitInsn(Opcodes.LCONST_0);
						m.visitVarInsn(Opcodes.LSTORE, 2);
						m.visitLdcInsn(-20000);
						m.visitVarInsn(Opcodes.ISTORE, 4);
						m.visitLdcInsn(-20000);
						m.visitVarInsn(Opcodes.ISTORE, 5);
					});
				}
				if (name.startsWith("glfwSet") && name.endsWith("Callback")) {
					String what = name.substring(7, name.length() - 8);
					if (CALLBACKS.contains(what) && desc.startsWith("(JLorg/lwjgl/")) {
						return atStart(mv, m -> {
							hook(m, "win", "java/util/function/LongConsumer");
							m.visitVarInsn(Opcodes.LLOAD, 0);
							m.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/LongConsumer", "accept", "(J)V", true);
							hook(m, "cb", "java/util/function/BiConsumer");
							m.visitLdcInsn(what.equals("WindowFocus") ? "Focus" : what);
							m.visitVarInsn(Opcodes.ALOAD, 2);
							m.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/BiConsumer", "accept", "(Ljava/lang/Object;Ljava/lang/Object;)V", true);
						});
					}
				}
				return mv;
			}
		}, 0);
		System.out.println("[pmlive] GLFW input taken over");
		return writer.toByteArray();
	}

	private static MethodVisitor atStart(MethodVisitor mv, java.util.function.Consumer<MethodVisitor> code) {
		return new MethodVisitor(Opcodes.ASM9, mv) {
			@Override
			public void visitCode() {
				super.visitCode();
				code.accept(mv);
			}
		};
	}

	// ------------------------------------------------------------------ SDL (Minecraft 26.3 and newer)

	private static final Set<String> SDL = Set.of("org/lwjgl/sdl/SDLVideo", "org/lwjgl/sdl/SDLEvents", "org/lwjgl/sdl/SDLKeyboard",
			"org/lwjgl/sdl/SDLMouse", "org/lwjgl/sdl/SDLClipboard", "org/lwjgl/sdl/SDLMessageBox", "org/lwjgl/sdl/SDLDialog");
	/** Answered "done" without doing anything: they would show, focus or move something on the real screen. */
	private static final Set<String> SDL_DONE = Set.of("SDL_ShowWindow", "SDL_RaiseWindow", "SDL_RestoreWindow", "SDL_MaximizeWindow",
			"SDL_MinimizeWindow", "SDL_FlashWindow", "SDL_SetWindowFullscreen", "SDL_WarpMouseInWindow", "SDL_WarpMouseGlobal",
			"SDL_SetWindowRelativeMouseMode", "SDL_CaptureMouse", "SDL_SetWindowMouseGrab", "SDL_SetWindowKeyboardGrab",
			"SDL_ShowSimpleMessageBox", "SDL_ShowMessageBox", "SDL_ShowOpenFileDialog", "SDL_ShowSaveFileDialog", "SDL_ShowOpenFolderDialog");

	static boolean isSdl(String name) {
		return SDL.contains(name);
	}

	static byte[] rewriteSdl(byte[] bytes, String cls, boolean live) {
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exc) {
				MethodVisitor mv = super.visitMethod(access, name, desc, sig, exc);
				if (SDL_DONE.contains(name)) {
					mv.visitCode();
					if (desc.endsWith("Z")) {
						mv.visitInsn(Opcodes.ICONST_1);
						mv.visitInsn(Opcodes.IRETURN);
					} else {
						mv.visitInsn(Opcodes.RETURN);
					}
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if (name.equals("SDL_CreateWindow") && desc.startsWith("(Ljava/")) {
					// the new window's handle (Vulkan never calls SDL_GL_SwapWindow, which tells it below)
					MethodVisitor told = !live ? mv : new MethodVisitor(Opcodes.ASM9, mv) {
						@Override
						public void visitInsn(int opcode) {
							if (opcode == Opcodes.LRETURN) {
								super.visitVarInsn(Opcodes.LSTORE, 3);
								hook(this, "win", "java/util/function/LongConsumer");
								super.visitVarInsn(Opcodes.LLOAD, 3);
								super.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/LongConsumer", "accept", "(J)V", true);
								super.visitVarInsn(Opcodes.LLOAD, 3);
							}
							super.visitInsn(opcode);
						}
					};
					return atStart(told, m -> {   // (title, w, h, flags): | SDL_WINDOW_HIDDEN | SDL_WINDOW_BORDERLESS (may be larger than the screen)
						m.visitVarInsn(Opcodes.LLOAD, 3);
						m.visitLdcInsn(0x18L);
						m.visitInsn(Opcodes.LOR);
						m.visitVarInsn(Opcodes.LSTORE, 3);
					});
				}
				if (!live) {
					return mv;
				}
				if (name.equals("SDL_GL_SwapWindow")) {
					return atStart(mv, m -> {
						hook(m, "win", "java/util/function/LongConsumer");
						m.visitVarInsn(Opcodes.LLOAD, 0);
						m.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/LongConsumer", "accept", "(J)V", true);
						hook(m, "swap", "java/lang/Runnable");
						m.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/lang/Runnable", "run", "()V", true);
					});
				}
				if (name.equals("SDL_PollEvent")) {   // a pretended event first, if there is one
					mv.visitCode();
					hook(mv, "event", "java/util/function/Predicate");
					mv.visitVarInsn(Opcodes.ALOAD, 0);
					mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/Predicate", "test", "(Ljava/lang/Object;)Z", true);
					mv.visitInsn(Opcodes.IRETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if (name.equals("SDL_GetKeyboardState")) {
					mv.visitCode();
					hook(mv, "keys", "java/util/function/Supplier");
					mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/Supplier", "get", "()Ljava/lang/Object;", true);
					mv.visitTypeInsn(Opcodes.CHECKCAST, "java/nio/ByteBuffer");
					mv.visitInsn(Opcodes.ARETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if ((name.equals("SDL_GetMouseState") || name.equals("SDL_GetGlobalMouseState")) && desc.startsWith("(Ljava/")) {
					mv.visitCode();
					hook(mv, name.equals("SDL_GetMouseState") ? "mouse" : "globalmouse", "java/util/function/ToIntBiFunction");
					mv.visitVarInsn(Opcodes.ALOAD, 0);
					mv.visitVarInsn(Opcodes.ALOAD, 1);
					mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/ToIntBiFunction", "applyAsInt", "(Ljava/lang/Object;Ljava/lang/Object;)I", true);
					mv.visitInsn(Opcodes.IRETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if (name.equals("SDL_GetClipboardText") && desc.endsWith(")Ljava/lang/String;")) {
					mv.visitCode();
					hook(mv, "getclip", "java/util/function/Supplier");
					mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/Supplier", "get", "()Ljava/lang/Object;", true);
					mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/String");
					mv.visitInsn(Opcodes.ARETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				if (name.equals("SDL_SetClipboardText")) {
					mv.visitCode();
					if (desc.equals("(Ljava/lang/CharSequence;)Z")) {
						hook(mv, "setclip", "java/util/function/Consumer");
						mv.visitVarInsn(Opcodes.ALOAD, 0);
						mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/Consumer", "accept", "(Ljava/lang/Object;)V", true);
					}
					mv.visitInsn(Opcodes.ICONST_1);
					mv.visitInsn(Opcodes.IRETURN);
					mv.visitMaxs(0, 0);
					mv.visitEnd();
					return null;
				}
				return mv;
			}
		}, 0);
		System.out.println("[pmlive] " + cls + " kept hidden");
		return writer.toByteArray();
	}
}
