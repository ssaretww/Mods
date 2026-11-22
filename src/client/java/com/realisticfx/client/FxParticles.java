package com.realisticfx.client;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Ambient + seasonal particles around the player. Everything is driven by FxConfig. */
public final class FxParticles {
	private FxParticles() {}

	private static final RandomSource R = RandomSource.create();
	private static double wind = 0;
	private static int fireworkTimer = 300;
	private static int spookyTimer = 600;

	private static final ParticleOptions[] AUTUMN = {
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.ORANGE_CONCRETE_POWDER.defaultBlockState()),
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.RED_CONCRETE_POWDER.defaultBlockState()),
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.YELLOW_CONCRETE_POWDER.defaultBlockState()),
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.BROWN_CONCRETE_POWDER.defaultBlockState())
	};
	private static final ParticleOptions[] HALLOWEEN_LEAVES = {
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.ORANGE_CONCRETE_POWDER.defaultBlockState()),
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.PURPLE_CONCRETE_POWDER.defaultBlockState()),
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.BLACK_CONCRETE_POWDER.defaultBlockState())
	};
	private static final ParticleOptions SNOW_BIG =
			new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.WHITE_CONCRETE_POWDER.defaultBlockState());

	private static final int[] PALETTE = {0xFF3B30, 0xFFCC00, 0x34C759, 0x0A84FF, 0xFF2D95, 0xFFFFFF, 0xFF9500};
	private static final FireworkExplosion.Shape[] SHAPES = {
			FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR,
			FireworkExplosion.Shape.BURST, FireworkExplosion.Shape.SMALL_BALL
	};

	/** Probabilistic rounding: 2.3 -> 2 (70%) or 3 (30%). */
	private static int roll(double x) {
		if (x <= 0) return 0;
		int n = (int) Math.floor(x);
		if (R.nextDouble() < x - n) n++;
		return Math.min(n, 220);
	}

	private static Vec3 randomPos(LocalPlayer p, double range, double minDy, double maxDy) {
		double a = R.nextDouble() * Math.PI * 2.0;
		double r = range * Math.sqrt(R.nextDouble());
		return new Vec3(p.getX() + Math.cos(a) * r, p.getY() + Mth.lerp(R.nextDouble(), minDy, maxDy), p.getZ() + Math.sin(a) * r);
	}

	private static boolean open(ClientLevel level, Vec3 v) {
		return level.getBlockState(BlockPos.containing(v.x, v.y, v.z)).isAir();
	}

	private static boolean outdoors(ClientLevel level, Vec3 v) {
		return level.getBrightness(LightLayer.SKY, BlockPos.containing(v.x, v.y, v.z)) >= 12;
	}

	private static double jitter(double amp) {
		return (R.nextDouble() - 0.5) * 2.0 * amp;
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer p = mc.player;
		FxConfig c = FxConfig.get();
		if (level == null || p == null || !c.masterEnabled || mc.isPaused()) return;

		wind += 0.004 * c.particleSpeed;
		double wx = (Math.sin(wind) * 0.6 + 0.4) * 0.02 * c.particleSpeed;
		double wz = Math.cos(wind * 0.7) * 0.012 * c.particleSpeed;

		long t = level.getDayTime() % 24000L;
		boolean night = t > 13000L && t < 23000L;
		float rain = level.getRainLevel(1.0f);
		double range = c.particleRange;
		double base = c.particleAmount * c.particleDensity * (range / 32.0);

		// ---------- ambient: dust motes by day, fireflies at night ----------
		if (c.ambientParticles) {
			if (c.dustMotes && !night && rain < 0.3f) {
				int n = roll(base * 0.35);
				for (int i = 0; i < n; i++) {
					Vec3 v = randomPos(p, range, -2, 6);
					if (open(level, v)) {
						level.addParticle(ParticleTypes.WHITE_ASH, v.x, v.y, v.z, wx * 0.5, 0.0, wz * 0.5);
					}
				}
			}
			if (c.fireflies && night && rain < 0.3f) {
				int n = roll(base * 0.08);
				for (int i = 0; i < n; i++) {
					Vec3 v = randomPos(p, range, -1, 4);
					if (open(level, v) && outdoors(level, v)) {
						level.addParticle(ParticleTypes.END_ROD, v.x, v.y, v.z, jitter(0.006), jitter(0.004), jitter(0.006));
					}
				}
			}
		}

		// ---------- seasonal ----------
		if (c.seasonalParticles) {
			switch (c.season) {
				case WINTER -> winter(level, p, c, base, range, wx, wz, night, rain);
				case AUTUMN -> autumn(level, p, base, range, wx, wz, AUTUMN, 0.45);
				case HALLOWEEN -> halloween(level, p, c, base, range, wx, wz);
				default -> { }
			}
		}
	}

	private static void winter(ClientLevel level, LocalPlayer p, FxConfig c, double base, double range,
							   double wx, double wz, boolean night, float rain) {
		int n = roll(base * 1.2);
		for (int i = 0; i < n; i++) {
			Vec3 v = randomPos(p, range, -1, 14);
			if (!open(level, v) || !outdoors(level, v)) continue;
			level.addParticle(ParticleTypes.SNOWFLAKE, v.x, v.y, v.z,
					wx * 2 + jitter(0.012), -0.03 - R.nextDouble() * 0.04, wz * 2 + jitter(0.012));
		}
		int big = roll(base * 0.22);
		for (int i = 0; i < big; i++) {
			Vec3 v = randomPos(p, range, 3, 14);
			if (!open(level, v) || !outdoors(level, v)) continue;
			level.addParticle(SNOW_BIG, v.x, v.y, v.z, wx * 2, -0.02, wz * 2);
		}

		if (c.newYearFireworks && night && rain < 0.5f && --fireworkTimer <= 0) {
			fireworkTimer = c.fireworkIntervalSec * 20 + R.nextInt(120);
			int bursts = 1 + R.nextInt(3);
			for (int i = 0; i < bursts; i++) firework(level, p);
		}
	}

	private static void autumn(ClientLevel level, LocalPlayer p, double base, double range,
							   double wx, double wz, ParticleOptions[] palette, double rate) {
		int want = roll(base * rate);
		int spawned = 0;
		// leaves fall from real tree canopies: look for a leaf block with air under it
		for (int attempt = 0; attempt < want * 8 && spawned < want; attempt++) {
			Vec3 v = randomPos(p, range, -4, 16);
			BlockPos bp = BlockPos.containing(v.x, v.y, v.z);
			if (level.getBlockState(bp).is(BlockTags.LEAVES) && level.getBlockState(bp.below()).isAir()) {
				level.addParticle(palette[R.nextInt(palette.length)], bp.getX() + R.nextDouble(), bp.getY() - 0.1,
						bp.getZ() + R.nextDouble(), wx * 3 + jitter(0.01), -0.015, wz * 3 + jitter(0.01));
				spawned++;
			}
		}
		// a few leaves drifting through open air so it also works away from trees
		int drift = roll(base * rate * 0.15);
		for (int i = 0; i < drift; i++) {
			Vec3 v = randomPos(p, range, 1, 10);
			if (open(level, v) && outdoors(level, v)) {
				level.addParticle(palette[R.nextInt(palette.length)], v.x, v.y, v.z, wx * 3, -0.02, wz * 3);
			}
		}
	}

	private static void halloween(ClientLevel level, LocalPlayer p, FxConfig c, double base, double range,
								  double wx, double wz) {
		autumn(level, p, base, range, wx, wz, HALLOWEEN_LEAVES, 0.25);

		int embers = roll(base * 0.35);
		for (int i = 0; i < embers; i++) {
			Vec3 v = randomPos(p, range, -1, 5);
			if (open(level, v)) {
				level.addParticle(ParticleTypes.SMALL_FLAME, v.x, v.y, v.z, wx, 0.012 + R.nextDouble() * 0.015, wz);
			}
		}
		int souls = roll(base * 0.12);
		for (int i = 0; i < souls; i++) {
			Vec3 v = randomPos(p, range * 0.8, -1, 3);
			if (open(level, v)) {
				level.addParticle(ParticleTypes.SOUL, v.x, v.y, v.z, jitter(0.01), 0.02 + R.nextDouble() * 0.02, jitter(0.01));
			}
		}
		int witch = roll(base * 0.1);
		for (int i = 0; i < witch; i++) {
			Vec3 v = randomPos(p, range * 0.7, 0, 4);
			if (open(level, v)) {
				level.addParticle(ParticleTypes.WITCH, v.x, v.y, v.z, jitter(0.02), 0.01, jitter(0.02));
			}
		}

		if (c.spookySounds && --spookyTimer <= 0) {
			spookyTimer = 600 + R.nextInt(1200);
			level.playLocalSound(p.getX() + jitter(20), p.getY(), p.getZ() + jitter(20), SoundEvents.WITHER_AMBIENT,
					SoundSource.AMBIENT, 0.25f, 0.5f + R.nextFloat() * 0.2f, false);
		}
	}

	private static void firework(ClientLevel level, LocalPlayer p) {
		double a = R.nextDouble() * Math.PI * 2.0;
		double d = 35 + R.nextDouble() * 35;
		double x = p.getX() + Math.cos(a) * d;
		double z = p.getZ() + Math.sin(a) * d;
		double y = p.getY() + 25 + R.nextDouble() * 30;
		int c1 = PALETTE[R.nextInt(PALETTE.length)];
		int c2 = PALETTE[R.nextInt(PALETTE.length)];
		FireworkExplosion ex = new FireworkExplosion(
				SHAPES[R.nextInt(SHAPES.length)],
				new IntArrayList(new int[]{c1, c2}),
				new IntArrayList(new int[]{0xFFFFFF}),
				R.nextBoolean(), true);
		level.createFireworks(x, y, z, 0.0, 0.0, 0.0, List.of(ex));
	}
}
