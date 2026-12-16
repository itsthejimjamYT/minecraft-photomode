package com.itsthejimjam.photomode.test.harness.mixin;

import java.util.Optional;

import com.itsthejimjam.photomode.test.harness.impl.WindowHooks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.DisplayData;
import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.MonitorManager;
import com.mojang.blaze3d.platform.VideoMode;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.WindowEventHandler;
import com.mojang.blaze3d.systems.GpuBackend;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game's window while tests run: the game sees the size the test asked for ({@code width} ...), the real window
 * keeps whatever it is, and focus / resize / iconify events from the OS are ignored. (The idea is Fabric's client
 * game test API's; this is written afresh against the game's own Window.)
 */
@Mixin(Window.class)
public abstract class WindowMixin implements WindowHooks {
	@Shadow private int x;
	@Shadow private int y;
	@Shadow private int windowedX;
	@Shadow private int windowedY;
	@Shadow private int width;
	@Shadow private int height;
	@Shadow private int windowedWidth;
	@Shadow private int windowedHeight;
	@Shadow private int framebufferWidth;
	@Shadow private int framebufferHeight;
	@Shadow private boolean fullscreen;
	@Shadow private boolean focused;
	@Shadow @Final private WindowEventHandler eventHandler;
	@Shadow @Final private MonitorManager monitorManager;
	@Shadow private Optional<VideoMode> preferredFullscreenVideoMode;

	@Shadow
	protected abstract void setMode();

	@Unique private int pm$defaultWidth;
	@Unique private int pm$defaultHeight;
	@Unique private int pm$realWidth;
	@Unique private int pm$realHeight;
	@Unique private int pm$realFbWidth;
	@Unique private int pm$realFbHeight;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void pm$init(WindowEventHandler handler, DisplayData data, String fullscreenMode, boolean exclusive, String title,
			MonitorManager monitors, GpuBackend backend, CallbackInfo ci) {
		pm$defaultWidth = data.width();
		pm$defaultHeight = data.height();
		pm$realWidth = width;
		pm$realHeight = height;
		pm$realFbWidth = framebufferWidth;
		pm$realFbHeight = framebufferHeight;
		width = windowedWidth = framebufferWidth = pm$defaultWidth;
		height = windowedHeight = framebufferHeight = pm$defaultHeight;
	}

	@Inject(method = {"onFocus", "onEnter", "onIconify"}, at = @At("HEAD"), cancellable = true)
	private void pm$noOsEvents(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "onResize", at = @At("HEAD"), cancellable = true)
	private void pm$osResized(long window, int w, int h, CallbackInfo ci) {
		pm$realWidth = w;
		pm$realHeight = h;
		ci.cancel();
	}

	@Inject(method = "onFramebufferResize", at = @At("HEAD"), cancellable = true)
	private void pm$osFramebufferResized(long window, int w, int h, CallbackInfo ci) {
		pm$realFbWidth = w;
		pm$realFbHeight = h;
		ci.cancel();
	}

	@WrapMethod(method = "setMode")
	private void pm$setMode(Operation<Void> original) {
		int w = width;
		int h = height;
		int ww = windowedWidth;
		int wh = windowedHeight;
		original.call();
		pm$realWidth = width;
		pm$realHeight = height;
		width = w;
		height = h;
		windowedWidth = ww;
		windowedHeight = wh;
	}

	@Inject(method = "setWindowed", at = @At("HEAD"), cancellable = true)
	private void pm$setWindowed(int w, int h, CallbackInfo ci) {
		fullscreen = false;
		pm$resize(w, h);
		ci.cancel();
	}

	@Override
	public int pm$realWidth() {
		return pm$realWidth;
	}

	@Override
	public int pm$realHeight() {
		return pm$realHeight;
	}

	@Override
	public int pm$realFramebufferWidth() {
		return pm$realFbWidth;
	}

	@Override
	public int pm$realFramebufferHeight() {
		return pm$realFbHeight;
	}

	@Override
	public void pm$resetSize() {
		pm$resize(pm$defaultWidth, pm$defaultHeight);
	}

	@Override
	public void pm$focus() {
		focused = true;
	}

	@Override
	public void pm$resize(int w, int h) {
		if (w == width && w == windowedWidth && w == framebufferWidth && h == height && h == windowedHeight && h == framebufferHeight) {
			return;
		}
		// the window grows / shrinks around its middle, kept inside its monitor
		Monitor monitor = monitorManager.findBestMonitor((Window) (Object) this);
		if (monitor != null) {
			VideoMode mode = monitor.getPreferredVidMode(preferredFullscreenVideoMode);
			x += (windowedWidth - w) / 2;
			y += (windowedHeight - h) / 2;
			x = Math.max(monitor.x(), Math.min(x, monitor.x() + mode.getWidth() - w));
			y = Math.max(monitor.y(), Math.min(y, monitor.y() + mode.getHeight() - h));
			windowedX = x;
			windowedY = y;
		}
		width = windowedWidth = framebufferWidth = w;
		height = windowedHeight = framebufferHeight = h;
		setMode();
		eventHandler.resizeGui();
	}
}
