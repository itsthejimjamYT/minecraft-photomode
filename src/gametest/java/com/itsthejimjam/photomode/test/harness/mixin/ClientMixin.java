package com.itsthejimjam.photomode.test.harness.mixin;

import java.util.Optional;

import com.itsthejimjam.photomode.test.harness.impl.Lockstep;
import com.itsthejimjam.photomode.test.harness.impl.Runner;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * The client side of the lockstep: one tick per frame at most, and between the task queue and the tick the client
 * waits for the test thread's turn. Also starts the tests (first tick with no loading overlay).
 */
@Mixin(Minecraft.class)
public class ClientMixin {
	@Unique
	private boolean pm$started;
	@Unique
	private Runnable pm$later;

	@WrapMethod(method = "run")
	private void pm$run(Operation<Void> original) throws Throwable {
		if (Lockstep.clientRunning) {
			throw new IllegalStateException("Client is already running");
		}
		Lockstep.clientRunning = true;
		Lockstep.register();
		try {
			original.call();
		} finally {
			Lockstep.clientEnded();
			if (Lockstep.testFailure != null) {
				throw Lockstep.testFailure;   // the game then ends with an error: the run is not green
			}
		}
	}

	@Inject(method = "emergencySave", at = @At("HEAD"))
	private void pm$crashed(CallbackInfo ci) {
		Lockstep.setCrashed();
		Lockstep.clientEnded();
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void pm$start(CallbackInfo ci) {
		if (!pm$started && ((Minecraft) (Object) this).gui.overlay() == null) {
			pm$started = true;
			Runner.start();
		}
	}

	/** At most one tick a frame: no catching up, so one test tick is one game tick. */
	@ModifyExpressionValue(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceGameTime(J)I"))
	private int pm$oneTick(int ticks, @Share("pm$ticks") LocalIntRef shared) {
		int one = Math.min(ticks, 1);
		shared.set(one);
		return one;
	}

	@Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runAllTasks()V", shift = At.Shift.AFTER))
	private void pm$afterTasks(CallbackInfo ci, @Share("pm$ticks") LocalIntRef shared) {
		if (shared.get() > 0) {
			pm$turn();
		}
	}

	/** The integrated server starts inside a busy wait: let the test thread's turn pass there too, and don't start it inside a task. */
	@Inject(method = "doWorldLoad", at = @At("HEAD"), cancellable = true)
	private void pm$deferWorldLoad(LevelStorageSource.LevelStorageAccess access, PackRepository packs, WorldStem stem,
			Optional<GameRules> rules, boolean newWorld, CallbackInfo ci) {
		if (Lockstep.taskToRun != null) {
			pm$later = () -> Minecraft.getInstance().doWorldLoad(access, packs, stem, rules, newWorld);
			ci.cancel();
		}
	}

	@Inject(method = "doWorldLoad", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;managedBlock(Ljava/util/function/BooleanSupplier;)V"))
	private void pm$worldLoadWait(CallbackInfo ci) {
		pm$turn();
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("HEAD"), cancellable = true)
	private void pm$deferDisconnect(Screen screen, boolean transferring, CallbackInfo ci) {
		if (Minecraft.getInstance().getSingleplayerServer() != null && Lockstep.taskToRun != null) {
			pm$later = () -> Minecraft.getInstance().disconnect(screen, transferring);
			ci.cancel();
		}
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V", shift = At.Shift.AFTER))
	private void pm$disconnectWait(CallbackInfo ci) {
		pm$turn();
	}

	@Unique
	private void pm$turn() {
		Lockstep.clientWaitsForTest();
		Runnable later = pm$later;
		pm$later = null;
		if (later != null) {
			later.run();
		}
	}

	@Inject(method = "getInstance", at = @At("HEAD"))
	private static void pm$notOnTestThread(CallbackInfoReturnable<Minecraft> cir) {
		if (Thread.currentThread() == Lockstep.testThread) {
			throw new IllegalStateException("Minecraft.getInstance() cannot be called from the test thread. Use runOnClient / computeOnClient");
		}
	}
}
