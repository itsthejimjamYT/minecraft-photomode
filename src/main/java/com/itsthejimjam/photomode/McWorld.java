package com.itsthejimjam.photomode;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
//? if >=1.21.2
import net.minecraft.world.entity.EntitySpawnReason;
//? if >=1.21.9 {
import net.minecraft.world.entity.player.PlayerSkin;
//?} else
/*import net.minecraft.client.resources.PlayerSkin;*/

import org.joml.Vector3f;

/**
 * Entities, players, items and the world as the game names them in each version: where the Studio, the takes and
 * the free camera would otherwise need a version block of their own.
 */
public final class McWorld {

	/** How dark the sky is now, 0 (day) .. 11, as the game's updateSkyBrightness counts it. Before 1.21.2 the client
	 *  world works it out only when it is made (its own sky uses another formula), so here it is worked out the same
	 *  way from the time, rain and thunder of this frame (Level.updateSkyBrightness of 1.21.1 / 1.20.1). */
	public static int skyDarken(net.minecraft.client.multiplayer.ClientLevel level) {
		//? if >=1.21.2 {
		return level.getSkyDarken();
		//?} else {
		/*double rain = 1.0 - level.getRainLevel(1.0f) * 5.0f / 16.0;
		double thunder = 1.0 - level.getThunderLevel(1.0f) * 5.0f / 16.0;
		double day = 0.5 + 2.0 * net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.cos(level.getTimeOfDay(1.0f) * 6.2831855f), -0.25, 0.25);
		return (int) ((1.0 - day * rain * thunder) * 11.0);
		*///?}
	}
	private McWorld() {
	}

	// ------------------------------------------------------------------ players

	public static UUID id(GameProfile g) {
		//? if >=1.21.9 {
		return g.id();
		//?} else
		/*return g.getId();*/
	}

	public static String name(GameProfile g) {
		//? if >=1.21.9 {
		return g.name();
		//?} else
		/*return g.getName();*/
	}

	public static com.mojang.authlib.properties.PropertyMap properties(GameProfile g) {
		//? if >=1.21.9 {
		return g.properties();
		//?} else
		/*return g.getProperties();*/
	}

	/** A profile with these skin properties. */
	public static GameProfile profile(UUID id, String name,
			com.google.common.collect.Multimap<String, com.mojang.authlib.properties.Property> props) {
		//? if >=1.21.9 {
		return new GameProfile(id, name, new com.mojang.authlib.properties.PropertyMap(props));
		//?} else {
		/*GameProfile g = new GameProfile(id, name);
		g.getProperties().putAll(props);
		return g;
		*///?}
	}

	/** Whether the game has item display entities (from 1.19.4): the Studio's placed items are made of them. */
	public static boolean itemDisplays() {
		//? if >=1.19.4 {
		return true;
		//?} else
		/*return false;*/
	}

	// ------------------------------------------------------------------ registries and ids

	/** What the registry holds under this id (a defaulted registry's default when nothing). */
	/** A player's skin as the game looks it up (no signature check). */
	public static java.util.function.Supplier<PlayerSkin> skinLookup(GameProfile g) {
		//? if >=1.21.9 {
		return Minecraft.getInstance().getSkinManager().createLookup(g, false);
		//?} else if >=1.20.2 {
		/*return Minecraft.getInstance().getSkinManager().lookupInsecure(g);
		*///?} else {
		/*var sm = Minecraft.getInstance().getSkinManager();
		return () -> {
			var tex = sm.getInsecureSkinInformation(g).get(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN);
			String model = tex == null ? net.minecraft.client.resources.DefaultPlayerSkin.getSkinModelName(g.getId())
					: tex.getMetadata("model") == null ? "default" : tex.getMetadata("model");
			//? if >=1.19 {
			return new PlayerSkin(sm.getInsecureSkinLocation(g), model);
			//?} else
			/^return new PlayerSkin(tex != null ? sm.registerTexture(tex, com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN) : net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin(g.getId()), model);^/
		};
		*///?}
	}

	/** Puts an entity the client made into its level (under the entity's own id). */
	public static void addEntity(net.minecraft.client.multiplayer.ClientLevel level, net.minecraft.world.entity.Entity e) {
		//? if >=1.20.2 {
		level.addEntity(e);
		//?} else
		/*level.putNonPlayerEntity(e.getId(), e);*/
	}

	/** The thing can be on a lead (before 1.21 only mobs could). */
	public static boolean leashable(net.minecraft.world.entity.Entity e) {
		//? if >=1.21 {
		return e instanceof net.minecraft.world.entity.Leashable;
		//?} else
		/*return e instanceof net.minecraft.world.entity.Mob;*/
	}

	/** Whom the thing's lead is tied to (null: none). */
	public static net.minecraft.world.entity.Entity leashHolder(net.minecraft.world.entity.Entity e) {
		//? if >=1.21 {
		return e instanceof net.minecraft.world.entity.Leashable l ? l.getLeashHolder() : null;
		//?} else
		/*return e instanceof net.minecraft.world.entity.Mob m ? m.getLeashHolder() : null;*/
	}

	/** Ties the thing's lead to h, or takes it off (null); nothing is sent or dropped. */
	public static void setLeash(net.minecraft.world.entity.Entity e, net.minecraft.world.entity.Entity h) {
		//? if >=1.21 {
		if (e instanceof net.minecraft.world.entity.Leashable l) {
			if (h == null) {
				l.setLeashData(null);
			} else {
				l.setLeashedTo(h, false);
			}
		}
		//?} else {
		/*if (e instanceof net.minecraft.world.entity.Mob m) {
			if (h == null) {
				m.dropLeash(false, false);
			} else {
				m.setLeashedTo(h, false);
			}
		}
		*///?}
	}

	/** The block a painting, item frame or lead knot hangs on (null for anything else). */
	public static net.minecraft.core.BlockPos attachedTo(net.minecraft.world.entity.Entity e) {
		//? if >=1.21 {
		return e instanceof net.minecraft.world.entity.decoration.BlockAttachedEntity b ? b.getPos() : null;
		//?} else
		/*return e instanceof net.minecraft.world.entity.decoration.HangingEntity b ? b.getPos() : null;*/
	}

	/** The character's size (the scale attribute; 1 before 1.21, which had none). */
	public static float scale(LivingEntity le) {
		//? if >=1.21 {
		var a = net.minecraft.world.entity.ai.attributes.Attributes.SCALE;
		return le.getAttributes().hasAttribute(a) ? (float) le.getAttributeValue(a) : 1.0f;
		//?} else
		/*return 1.0f;*/
	}

	public static void setScale(LivingEntity le, float scale) {
		//? if >=1.21 {
		var a = le.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
		if (a != null) {
			a.setBaseValue(scale);
		}
		//?}
	}

	/** A player's skin as drawn now. */
	public static PlayerSkin skin(net.minecraft.client.player.AbstractClientPlayer p) {
		//? if >=1.20.2 {
		return p.getSkin();
		//?} else
		/*return new PlayerSkin(p.getSkinTextureLocation(), p.getModelName());*/
	}

	/** The skin the server gave for a player on the list. */
	public static java.util.function.Supplier<PlayerSkin> skin(net.minecraft.client.multiplayer.PlayerInfo i) {
		//? if >=1.20.2 {
		return i::getSkin;
		//?} else
		/*return () -> new PlayerSkin(i.getSkinLocation(), i.getModelName());*/
	}

	/** The texture of a skin's body. */
	public static Identifier skinTexture(PlayerSkin s) {
		//? if >=1.21.9 {
		return s.body().texturePath();
		//?} else
		/*return s.texture();*/
	}

	public static <T> T byId(Registry<T> r, Identifier id) {
		//? if >=1.21.2 {
		return r.getValue(id);
		//?} else
		/*return r.get(id);*/
	}

	public static Identifier soundId(SoundEvent s) {
		//? if >=1.21.2 {
		return s.location();
		//?} else
		/*return s.getLocation();*/
	}

	public static Identifier dimension(Level level) {
		//? if >=1.21.11 {
		return level.dimension().identifier();
		//?} else
		/*return level.dimension().location();*/
	}

	// ------------------------------------------------------------------ entities

	/** A new entity of this kind, made the way a command (or, load: a saved world) makes one; null if it can't be. */
	public static <T extends Entity> T create(EntityType<T> type, Level level, boolean load) {
		//? if >=1.21.2 {
		return type.create(level, load ? EntitySpawnReason.LOAD : EntitySpawnReason.COMMAND);
		//?} else
		/*return type.create(level);*/
	}

	public static void snapTo(Entity e, double x, double y, double z, float yaw, float pitch) {
		//? if >=1.21.2 {
		e.snapTo(x, y, z, yaw, pitch);
		//?} else
		/*e.moveTo(x, y, z, yaw, pitch);*/
	}

	public static void ride(Entity e, Entity vehicle) {
		//? if >=1.21.2 {
		e.startRiding(vehicle, true, false);
		//?} else
		/*e.startRiding(vehicle, true);*/
	}

	/** The game's fraction of a tick for the picture now (runs: the entity's clock is not frozen). */
	public static float partialTick(boolean runs) {
		//? if >=1.21.2 {
		return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(runs);
		//?} else if >=1.21 {
		/*return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(runs);
		*///?} else
		/*return Minecraft.getInstance().getFrameTime();*/
	}

	/** A particle exactly as the game was asked for it (overrideLimiter: shown however few particles are set; always:
	 *  shown even at the lowest particle setting). */
	public static void addParticle(net.minecraft.client.multiplayer.ClientLevel l, net.minecraft.core.particles.ParticleOptions p,
			boolean overrideLimiter, boolean always, double x, double y, double z, double xd, double yd, double zd) {
		//? if >=1.21.2 {
		((com.itsthejimjam.photomode.mixin.LevelParticleInvoker) l).photomode$addParticle(p, overrideLimiter, always, x, y, z, xd, yd, zd);
		//?} else
		/*Minecraft.getInstance().levelRenderer.addParticle(p, overrideLimiter, always, x, y, z, xd, yd, zd);*/
	}

	/** How far a stride goes for this character's size (before 1.21.2 the game has no such value: 1). */
	public static float walkScale(LivingEntity e) {
		//? if >=1.21.2 {
		return ((com.itsthejimjam.photomode.mixin.WalkAnimationAccessor) e.walkAnimation).photomode$positionScale();
		//?} else
		/*return 1.0f;*/
	}

	public static void setWalkScale(LivingEntity e, float v) {
		//? if >=1.21.2
		((com.itsthejimjam.photomode.mixin.WalkAnimationAccessor) e.walkAnimation).photomode$setPositionScale(v);
	}

	// ------------------------------------------------------------------ the creative inventory's tabs

	/** The game's own item tabs (categories only, not search / hotbar / inventory), filled for this world. */
	public static java.util.List<net.minecraft.world.item.CreativeModeTab> creativeTabs() {
		java.util.List<net.minecraft.world.item.CreativeModeTab> out = new java.util.ArrayList<>();
		//? if >=1.20 {
		Minecraft mc = Minecraft.getInstance();
		net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(), false, mc.level.registryAccess());
		for (var tab : net.minecraft.world.item.CreativeModeTabs.tabs()) {
			if (tab.getType() == net.minecraft.world.item.CreativeModeTab.Type.CATEGORY) {
				out.add(tab);
			}
		}
		//?} else {
		/*for (var tab : net.minecraft.world.item.CreativeModeTab.TABS) {
			if (tab != net.minecraft.world.item.CreativeModeTab.TAB_SEARCH && tab != net.minecraft.world.item.CreativeModeTab.TAB_HOTBAR
					&& tab != net.minecraft.world.item.CreativeModeTab.TAB_INVENTORY) {
				out.add(tab);
			}
		}
		*///?}
		return out;
	}

	/** What a tab shows. */
	public static java.util.Collection<ItemStack> tabItems(net.minecraft.world.item.CreativeModeTab t) {
		//? if >=1.20 {
		return t.getDisplayItems();
		//?} else {
		/*net.minecraft.core.NonNullList<ItemStack> l = net.minecraft.core.NonNullList.create();
		t.fillItemList(l);
		return l;
		*///?}
	}

	/** A tab by its 1.20 id ("combat", "tools_and_utilities"), or null. */
	public static net.minecraft.world.item.CreativeModeTab creativeTab(String id) {
		//? if >=1.20 {
		return byId(net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace(id));
		//?} else {
		/*/^ before 1.20 tabs have folder names; the tools tab is "tools" ^/
		String name = id.equals("tools_and_utilities") ? "tools" : id;
		for (var t : net.minecraft.world.item.CreativeModeTab.TABS) {
			if (t.getRecipeFolderName().equals(name)) {
				return t;
			}
		}
		return null;
		*///?}
	}

	/** The world an entity is in (before 1.20 a field). */
	public static Level level(Entity e) {
		//? if >=1.20 {
		return e.level();
		//?} else
		/*return e.level;*/
	}

	public static boolean onGround(Entity e) {
		//? if >=1.20 {
		return e.onGround();
		//?} else
		/*return e.isOnGround();*/
	}

	/** Where the legs are in their stride (before 1.19.4 fields of the entity itself: WalkAnimationAccessor). */
	public static com.itsthejimjam.photomode.mixin.WalkAnimationAccessor walk(LivingEntity e) {
		//? if >=1.19.4 {
		return (com.itsthejimjam.photomode.mixin.WalkAnimationAccessor) e.walkAnimation;
		//?} else
		/*return (com.itsthejimjam.photomode.mixin.WalkAnimationAccessor) e;*/
	}

	/** Every synced value of an entity, by id (an array from 1.20.5, a map before). */
	public static net.minecraft.network.syncher.SynchedEntityData.DataItem<?>[] dataItems(net.minecraft.network.syncher.SynchedEntityData d) {
		//? if >=1.20.5 {
		return ((com.itsthejimjam.photomode.mixin.SyncedDataAccessor) d).photomode$items();
		//?} else {
		/*var map = ((com.itsthejimjam.photomode.mixin.SyncedDataAccessor) d).photomode$items();
		int n = 0;
		for (int id : map.keySet()) {
			n = Math.max(n, id + 1);
		}
		var out = new net.minecraft.network.syncher.SynchedEntityData.DataItem<?>[n];   /^ ids are numbered from 0 up with no gap ^/
		map.forEach((id, it) -> out[id] = it);
		return out;
		*///?}
	}

	/** A copy of one synced value, as a packet carries it. */
	public static net.minecraft.network.syncher.SynchedEntityData.DataValue<?> dataValue(net.minecraft.network.syncher.SynchedEntityData.DataItem<?> it) {
		//? if >=1.19.3 {
		return it.value();
		//?} else
		/*return net.minecraft.network.syncher.SynchedEntityData.DataValue.of(it);*/
	}

	public static void assignData(net.minecraft.network.syncher.SynchedEntityData d, java.util.List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> values) {
		//? if >=1.19.3 {
		d.assignValues(values);
		//?} else
		/*net.minecraft.network.syncher.SynchedEntityData.DataValue.assign(d, values);*/
	}

	/** Every particle goes. */
	public static void clearParticles() {
		Minecraft mc = Minecraft.getInstance();
		//? if >=1.21.2 {
		mc.particleEngine.clearParticles();
		//?} else
		/*mc.particleEngine.setLevel(mc.level);   /^ the same world again: what it does first is clear every particle ^/*/
	}

	/** The cracks of a block being mined, as the game shows them on this client. */
	public static void breakingEffect(net.minecraft.client.multiplayer.ClientLevel l, net.minecraft.core.BlockPos pos,
			net.minecraft.core.Direction dir) {
		//? if >=26.3 {
		/*l.addBreakingBlockEffects(pos, dir, false);
		*///?} else if >=1.21.2 {
		l.addBreakingBlockEffect(pos, dir);
		//?} else
		/*Minecraft.getInstance().particleEngine.crack(pos, dir);*/
	}

	// ------------------------------------------------------------------ worn things

	/** The slot a thing is worn in by its own data (armor, heads, animal armor ...), or null: held only. */
	public static EquipmentSlot wornSlot(Item i) {
		//? if >=1.21.2 {
		var eq = new ItemStack(i).get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
		return eq == null ? null : eq.slot();
		//?} else if >=1.19.4 {
		/*var eq = net.minecraft.world.item.Equipable.get(new ItemStack(i));
		return eq == null ? null : eq.getEquipmentSlot();
		*///?} else {
		/*/^ before 1.19.4 the game's own choice of slot (heads, armor, elytra, shield; else the main hand) ^/
		EquipmentSlot s = LivingEntity.getEquipmentSlotForItem(new ItemStack(i));
		return s == EquipmentSlot.MAINHAND ? null : s;
		*///?}
	}

	/** This character can wear the thing in that slot (animal: only things made for some kinds of animal). */
	public static boolean wearable(Item i, LivingEntity e, EquipmentSlot s, boolean animal) {
		//? if >=1.21.2 {
		var eq = new ItemStack(i).get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
		//? if >=26.1 {
		return eq != null && eq.slot() == s && eq.canBeEquippedBy(e.typeHolder())
		//?} else
		/*return eq != null && eq.slot() == s && eq.canBeEquippedBy(e.getType())*/
				&& (!animal || eq.allowedEntities().isPresent());
		//?} else if >=1.21 {
		/*ItemStack st = new ItemStack(i);
		var eq = net.minecraft.world.item.Equipable.get(st);
		if (eq == null || eq.getEquipmentSlot() != s) {
			return false;
		}
		/^ animal armor (horses, wolves): the animal says which it takes; worn things of people fit anyone ^/
		return !animal ? s.getType() == EquipmentSlot.Type.HUMANOID_ARMOR
				: e instanceof net.minecraft.world.entity.Mob m && m.isBodyArmorItem(st);
		*///?} else {
		/*ItemStack st = new ItemStack(i);
		if (e instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h) {
			/^ a horse's armor is worn in its chest slot; nothing else fits a horse ^/
			return s == EquipmentSlot.CHEST && h.canWearArmor() && h.isArmor(st);
		}
		return wornSlot(i) == s && !animal;
		*///?}
	}

	/** The slot is an animal's armor (shown as ARMOR). */
	public static boolean animalArmor(LivingEntity e, EquipmentSlot s) {
		//? if >=1.21 {
		return s == EquipmentSlot.BODY;
		//?} else
		/*return s == EquipmentSlot.CHEST && e instanceof net.minecraft.world.entity.animal.horse.AbstractHorse;*/
	}

	/** The slots of animal gear (armor, saddle) the game has in this version. */
	public static EquipmentSlot[] animalSlots() {
		//? if >=1.21.2 {
		return new EquipmentSlot[] {EquipmentSlot.BODY, EquipmentSlot.SADDLE};
		//?} else if >=1.21 {
		/*return new EquipmentSlot[] {EquipmentSlot.BODY};
		*///?} else
		/*return new EquipmentSlot[] {EquipmentSlot.CHEST};*/
	}

	// ------------------------------------------------------------------ the camera and screens

	public static Vec3 camPos(Camera c) {
		//? if >=1.21.2 {
		return c.position();
		//?} else
		/*return c.getPosition();*/
	}

	public static float camYaw(Camera c) {
		//? if >=1.21.2 {
		return c.yRot();
		//?} else
		/*return c.getYRot();*/
	}

	public static float camPitch(Camera c) {
		//? if >=1.21.2 {
		return c.xRot();
		//?} else
		/*return c.getXRot();*/
	}

	public static org.joml.Vector3fc camForward(Camera c) {
		//? if >=1.21.2 {
		return c.forwardVector();
		//?} else if >=1.19.3 {
		/*return c.getLookVector();
		*///?} else
		/*return PmJoml.of(c.getLookVector());*/
	}

	public static org.joml.Vector3fc camUp(Camera c) {
		//? if >=1.21.2 {
		return c.upVector();
		//?} else if >=1.19.3 {
		/*return c.getUpVector();
		*///?} else
		/*return PmJoml.of(c.getUpVector());*/
	}

	public static org.joml.Vector3fc camLeft(Camera c) {
		//? if >=1.21.2 {
		return c.leftVector();
		//?} else if >=1.19.3 {
		/*return c.getLeftVector();
		*///?} else
		/*return PmJoml.of(c.getLeftVector());*/
	}

	/** Opens a screen (null: closes the one open). */
	public static void setScreen(Screen s) {
		//? if >=1.21.2 {
		Minecraft.getInstance().setScreenAndShow(s);
		//?} else
		/*Minecraft.getInstance().setScreen(s);*/
	}

	//? if <1.21.2 {
	/*/^ ------------------------------------------------------------------ drawing, before 1.21.2
	   The game draws a character straight from the entity: no render state is filled in first. What the Studio and the
	   takes change in what is drawn (the 26.2 code writes it into the render state) goes into these stand-ins, which
	   TakeDrawMixin fills in, Studio.tag changes, and the entity's own values carry to the renderer while it draws. ^/

	/^* Stand-in for the game's render state of anything drawn. ^/
	public static class EntityRenderState {
		public float ageInTicks;
		public net.minecraft.network.chat.Component nameTag;
	}

	/^* Stand-in for a living thing's render state: place (world), body turn, head turn against the body, size. ^/
	public static class LivingEntityRenderState extends EntityRenderState {
		public double x, y, z;
		public float bodyRot, yRot, xRot, eyeHeight, scale = 1.0f;
	}

	private static final class Drawing {
		Entity entity;
		EntityRenderState state;
		float age;
		float body, bodyO, head, headO, pitch, pitchO;
		boolean turned;
		final java.util.Set<net.minecraft.client.model.Model> posed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		net.minecraft.client.model.Model main;
		net.minecraft.client.model.geom.PartPose[] mainPose;
		/^ every part the joint edits went on, with its place and turn as the game left it (see keep) ^/
		final java.util.Map<net.minecraft.client.model.geom.ModelPart, net.minecraft.client.model.geom.PartPose> kept =
				new java.util.IdentityHashMap<>();
	}

	/^* From Studio.applyPose, before the joint edits go on a model drawn for a character: before 1.21.2 the game sets
	 *  up only some parts each frame (from 1.21.2 every part starts from its baked pose), so the parts are put back
	 *  as the game left them once the character is drawn (drawEnd); otherwise the edits would pile up frame by frame
	 *  and also show on other things drawn with the same model. ^/
	public static void keep(net.minecraft.client.model.geom.ModelPart root) {
		Drawing d = DRAWING.peek();
		if (d != null) {
			root.getAllParts().forEach(p -> d.kept.putIfAbsent(p, p.storePose()));
		}
	}

	private static final java.util.ArrayDeque<Drawing> DRAWING = new java.util.ArrayDeque<>();
	private static final Object NONE = new Object();

	/^* From TakeDrawMixin, as the game starts drawing an entity at moment part: the stand-in state is filled in and
	 *  shown to the Studio; returns how far the Studio moved it (blocks), or null. ^/
	public static double[] drawBegin(Entity e, float part) {
		Drawing d = new Drawing();
		d.entity = e;
		d.age = e.tickCount + part;
		DRAWING.push(d);
		if (!(e instanceof LivingEntity le)) {
			EntityRenderState s = new EntityRenderState();
			s.ageInTicks = d.age;
			s.nameTag = e.getDisplayName();
			d.state = s;   // as in 26.2 only living things are shown to the Studio
			return null;
		}
		LivingEntityRenderState s = new LivingEntityRenderState();
		s.ageInTicks = d.age;
		s.nameTag = e.getDisplayName();
		s.x = net.minecraft.util.Mth.lerp(part, e.xOld, e.getX());
		s.y = net.minecraft.util.Mth.lerp(part, e.yOld, e.getY());
		s.z = net.minecraft.util.Mth.lerp(part, e.zOld, e.getZ());
		s.bodyRot = net.minecraft.util.Mth.rotLerp(part, le.yBodyRotO, le.yBodyRot);
		float head = net.minecraft.util.Mth.rotLerp(part, le.yHeadRotO, le.yHeadRot);
		s.yRot = net.minecraft.util.Mth.wrapDegrees(head - s.bodyRot);
		s.xRot = net.minecraft.util.Mth.lerp(part, le.xRotO, le.getXRot());
		s.eyeHeight = le.getEyeHeight();
		s.scale = le.getScale();
		d.state = s;
		double x = s.x, y = s.y, z = s.z;
		float body = s.bodyRot, yRot = s.yRot, xRot = s.xRot;
		Studio.tag(e, s);
		if (s.bodyRot != body || s.yRot != yRot || s.xRot != xRot) {
			// the renderer reads the turns from the entity: both ticks hold the changed ones while it draws
			d.turned = true;
			d.body = le.yBodyRot;
			d.bodyO = le.yBodyRotO;
			d.head = le.yHeadRot;
			d.headO = le.yHeadRotO;
			d.pitch = le.getXRot();
			d.pitchO = le.xRotO;
			le.yBodyRot = le.yBodyRotO = s.bodyRot;
			le.yHeadRot = le.yHeadRotO = s.bodyRot + s.yRot;
			le.setXRot(s.xRot);
			le.xRotO = s.xRot;
		}
		return s.x != x || s.y != y || s.z != z ? new double[] {s.x - x, s.y - y, s.z - z} : null;
	}

	/^* From TakeDrawMixin, when the entity is drawn: its own values back. ^/
	public static void drawEnd(Entity e) {
		Drawing d = DRAWING.poll();
		if (d != null) {
			d.kept.forEach(net.minecraft.client.model.geom.ModelPart::loadPose);
		}
		if (d == null || !d.turned || !(d.entity instanceof LivingEntity le)) {
			return;
		}
		le.yBodyRot = d.body;
		le.yBodyRotO = d.bodyO;
		le.yHeadRot = d.head;
		le.yHeadRotO = d.headO;
		le.setXRot(d.pitch);
		le.xRotO = d.pitchO;
	}

	private static Drawing drawing(Entity e) {
		Drawing d = DRAWING.peek();
		return d != null && d.entity == e ? d : null;
	}

	/^* The model's clock: a Studio character's held one (IDLE ANIMATION Off) moves the game's own by the same amount. ^/
	public static float age(Entity e, float game) {
		Drawing d = drawing(e);
		return d == null ? game : game + d.state.ageInTicks - d.age;
	}

	/^* Whether a name goes over this entity (none with Hide Name Tags, none over a placed Studio character). ^/
	public static boolean nameShown(Entity e) {
		Drawing d = drawing(e);
		return !Studio.hideTags() && (d == null || d.state.nameTag != null);
	}

	/^* From StudioTagMixin, right after the game set the character's own model up: its joint edits go on. ^/
	public static void posed(net.minecraft.client.model.EntityModel<?> model, Entity e) {
		Drawing d = drawing(e);
		if (d != null) {
			d.posed.add(model);
			if (model instanceof net.minecraft.client.model.HumanoidModel<?> h) {
				// as the game set it up: the armour's model copies these, and gets the edits of its own (see copied)
				d.main = model;
				d.mainPose = new net.minecraft.client.model.geom.PartPose[] {h.head.storePose(), h.hat.storePose(),
						h.body.storePose(), h.rightArm.storePose(), h.leftArm.storePose(), h.rightLeg.storePose(),
						h.leftLeg.storePose()};
			}
		}
		Studio.applyPose(model, d == null ? NONE : d.state, true);
		if (model instanceof net.minecraft.client.model.HumanoidModel<?> h) {
			// before 1.21.2 the outer layers (hat, jacket, sleeves, trousers) are parts of their own that the game
			// copied from the inner ones before the edits: copied again
			h.hat.copyFrom(h.head);
			if (model instanceof net.minecraft.client.model.PlayerModel<?> p) {
				outer(p.jacket, p.body, null);
				outer(p.leftSleeve, p.leftArm, "left_arm");
				outer(p.rightSleeve, p.rightArm, "right_arm");
				outer(p.leftPants, p.leftLeg, "left_leg");
				outer(p.rightPants, p.rightLeg, "right_leg");
			}
		}
	}

	/^ An outer layer follows its limb; with the limb bent at its middle joint the layer (one straight piece here)
	   is left out rather than drawn straight over the bent limb. ^/
	private static void outer(net.minecraft.client.model.geom.ModelPart layer, net.minecraft.client.model.geom.ModelPart limb,
			String name) {
		layer.copyFrom(limb);
		if (name != null) {
			net.minecraft.client.model.geom.ModelPart lower =
					((com.itsthejimjam.photomode.mixin.ModelPartAccessor) (Object) limb).photomode$children().get(name + "_lower");
			if (lower != null && (lower.xRot != 0.0f || lower.yRot != 0.0f || lower.zRot != 0.0f)) {
				layer.visible = false;
			}
		}
	}

	/^* From StudioCopyMixin: a layer's model (armour) took the character's model as it now stands, edits and all;
	 *  it gets the game's own set-up instead, so its own edits are not added twice. ^/
	public static void copied(net.minecraft.client.model.HumanoidModel<?> from, net.minecraft.client.model.HumanoidModel<?> to) {
		Drawing d = DRAWING.peek();
		if (d == null || d.main != from || d.mainPose == null || to == from) {
			return;
		}
		net.minecraft.client.model.geom.ModelPart[] parts = {to.head, to.hat, to.body, to.rightArm, to.leftArm, to.rightLeg,
				to.leftLeg};
		for (int i = 0; i < parts.length; i++) {
			parts[i].loadPose(d.mainPose[i]);
		}
	}

	/^* From StudioPoseMixin, as a model is drawn: a layer's model (armour, a sheep's wool ...) gets the joint edits
	 *  of the character drawn, once. ^/
	public static void layer(net.minecraft.client.model.Model model) {
		Drawing d = DRAWING.peek();
		if (d == null || !(d.entity instanceof LivingEntity) || !d.posed.add(model)) {
			return;
		}
		Studio.applyPose(model, d.state, false);
	}

	/^ The model's root part: the game keeps one only in some models, so every part baked is noted with its root. ^/
	private static final java.util.Map<net.minecraft.client.model.geom.ModelPart, net.minecraft.client.model.geom.ModelPart> ROOTS =
			java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
	private static final java.util.Map<Class<?>, java.util.List<java.lang.reflect.Field>> PART_FIELDS = new java.util.HashMap<>();

	/^* From ModelBakeMixin: a model's parts, as the game builds them. ^/
	public static void baked(net.minecraft.client.model.geom.ModelPart root) {
		root.getAllParts().forEach(p -> ROOTS.put(p, root));
	}

	/^* The root part of a model (null: not known, then nothing is edited). ^/
	public static net.minecraft.client.model.geom.ModelPart root(net.minecraft.client.model.Model model) {
		if (model instanceof net.minecraft.client.model.HierarchicalModel<?> h) {
			return h.root();
		}
		java.util.List<java.lang.reflect.Field> fields = PART_FIELDS.computeIfAbsent(model.getClass(), c -> {
			java.util.List<java.lang.reflect.Field> out = new java.util.ArrayList<>();
			for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
				for (java.lang.reflect.Field f : k.getDeclaredFields()) {
					if (f.getType() == net.minecraft.client.model.geom.ModelPart.class
							&& !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
						try {
							f.setAccessible(true);
							out.add(f);
						} catch (RuntimeException ex) {
							// not readable: left out
						}
					}
				}
			}
			return out;
		});
		for (java.lang.reflect.Field f : fields) {
			try {
				Object p = f.get(model);
				net.minecraft.client.model.geom.ModelPart r = p == null ? null : ROOTS.get(p);
				if (r != null) {
					return r;
				}
			} catch (IllegalAccessException ex) {
				// not readable: the next one
			}
		}
		return null;
	}
	*///?}
}
