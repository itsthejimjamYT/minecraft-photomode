package com.itsthejimjam.photomode.legacy;

import java.nio.ByteBuffer;

import com.mojang.blaze3d.platform.NativeImage;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;

/**
 * Minecraft before 1.21.2: stand-in for the game's command encoder. OpenGL runs the commands at once; a copy into a
 * buffer for reading is finished (and its "done" run) before the call returns.
 */
public final class CommandEncoder {
	CommandEncoder() {
	}

	public void writeToBuffer(GpuBufferSlice slice, ByteBuffer data) {
		GpuBuffer b = slice.buffer();
		if (b.memory != null) {
			ByteBuffer dst = b.memory.duplicate();
			dst.position((int) slice.offset());
			dst.put(data.duplicate());
			return;
		}
		int was = GL11.glGetInteger(GL31.GL_UNIFORM_BUFFER_BINDING);
		GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, b.glId);
		GL15.glBufferSubData(GL31.GL_UNIFORM_BUFFER, slice.offset(), data);
		GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, was);
	}

	public void writeToTexture(GpuTexture t, NativeImage img) {
		int[] st = GlState.saveTexture();
		int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
		GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, t.glId());
		int min = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
		int mag = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);
		img.upload(0, 0, 0, false);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, t.glId());
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, min);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, mag);
		GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
		GlState.restoreTexture(st);
	}

	private static int readFbo, drawFbo;

	/** A rectangle of one texture to a place in another (colour or depth). */
	public void copyTextureToTexture(GpuTexture src, GpuTexture dst, int mip, int dstX, int dstY, int srcX, int srcY, int w, int h) {
		boolean depth = src.getFormat().hasDepthAspect();
		if (readFbo == 0) {
			readFbo = GL30.glGenFramebuffers();
			drawFbo = GL30.glGenFramebuffers();
		}
		int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		int oldDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
		int point = depth ? GL30.GL_DEPTH_ATTACHMENT : GL30.GL_COLOR_ATTACHMENT0;
		int other = depth ? GL30.GL_COLOR_ATTACHMENT0 : GL30.GL_DEPTH_ATTACHMENT;
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
		GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, other, GL11.GL_TEXTURE_2D, 0, 0);
		GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, point, GL11.GL_TEXTURE_2D, src.glId(), mip);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
		GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, other, GL11.GL_TEXTURE_2D, 0, 0);
		GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, point, GL11.GL_TEXTURE_2D, dst.glId(), mip);
		boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		if (depth) {
			GL11.glDepthMask(true);   // a blit of depth is masked by the depth write mask
		}
		GL30.glBlitFramebuffer(srcX, srcY, srcX + w, srcY + h, dstX, dstY, dstX + w, dstY + h,
				depth ? GL11.GL_DEPTH_BUFFER_BIT : GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
		GL11.glDepthMask(depthMask);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
		GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, point, GL11.GL_TEXTURE_2D, 0, 0);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
		GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, point, GL11.GL_TEXTURE_2D, 0, 0);
		if (scissor) {
			GL11.glEnable(GL11.GL_SCISSOR_TEST);
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldDraw);
	}

	/** The whole texture (bottom row first, as OpenGL keeps it) into a buffer the CPU reads; then done. */
	public void copyTextureToBuffer(GpuTexture t, GpuBuffer buffer, long offset, Runnable done, int mip) {
		if (buffer.memory != null) {
			GpuFormat f = t.getFormat();
			int[] st = GlState.saveTexture();
			int pack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
			int align = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
			int row = GL11.glGetInteger(GL12.GL_PACK_ROW_LENGTH);
			int skipR = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
			int skipP = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
			GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH, 0);
			GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
			GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, t.glId());
			ByteBuffer dst = buffer.memory.duplicate();
			dst.position((int) offset);
			long need = (long) t.getWidth(mip) * t.getHeight(mip) * f.blockSize();
			if (dst.remaining() >= need) {
				GL11.glGetTexImage(GL11.GL_TEXTURE_2D, mip, f.format, f.type, dst);
			}
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, align);
			GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH, row);
			GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, skipR);
			GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, skipP);
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pack);
			GlState.restoreTexture(st);
		}
		done.run();
	}

	public GpuBufferSlice.MappedView mapBuffer(GpuBuffer buffer, boolean read, boolean write) {
		return new GpuBufferSlice.MappedView(buffer.memory.duplicate().clear().order(java.nio.ByteOrder.nativeOrder()));
	}

	public GpuBufferSlice.MappedView mapBuffer(GpuBufferSlice slice, boolean read, boolean write) {
		ByteBuffer d = slice.buffer().memory.duplicate();
		d.position((int) slice.offset()).limit((int) (slice.offset() + slice.length()));
		return new GpuBufferSlice.MappedView(d.slice().order(java.nio.ByteOrder.nativeOrder()));
	}

	public GpuQuery timerQueryBegin() {
		int q = GL15.glGenQueries();
		GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, q);
		return new GpuQuery(q);
	}

	public void timerQueryEnd(GpuQuery q) {
		GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
	}
}
