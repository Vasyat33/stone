package com.example.stonegeo;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;

public class GeomancerStaffItem extends Item {
    private static final int MAX_BOULDERS = 3;
    // Зберігається лише до перезапуску гри
    private static final Map<UUID, Deque<GlobalPos>> BOULDERS = new HashMap<>();

    public GeomancerStaffItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level instanceof ServerLevel server) {
            HitResult hit = player.pick(16.0, 1.0F, false);
            int cooldown = 0;
            if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos target = block.getBlockPos();
                if (player.isShiftKeyDown()) {
                    if (level.getBlockState(target).is(StoneGeo.BOULDER.get())) {
                        spikes(server, player, target);
                        cooldown = 60;
                    }
                } else if (raise(server, player, stack, block)) {
                    cooldown = 20;
                }
            } else if (player.isShiftKeyDown()) {
                // Кам'яна броня: присісти й дивитися в небо
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 1));
                burst(server, player.blockPosition());
                cooldown = 400;
            }
            if (cooldown > 0) player.getCooldowns().addCooldown(this, cooldown);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private boolean raise(ServerLevel level, Player player, ItemStack stack, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
        BlockState boulder = StoneGeo.BOULDER.get().defaultBlockState();
        if (!player.mayUseItemAt(pos, hit.getDirection(), stack)
                || !level.mayInteract(player, pos)
                || !level.getBlockState(pos).canBeReplaced()
                || !level.getFluidState(pos).isEmpty()
                || !level.isUnobstructed(boulder, pos, CollisionContext.empty())) return false;

        Deque<GlobalPos> mine = BOULDERS.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
        mine.removeIf(p -> {
            ServerLevel l = level.getServer().getLevel(p.dimension());
            return l == null || (l.isLoaded(p.pos()) && !l.getBlockState(p.pos()).is(StoneGeo.BOULDER.get()));
        });
        while (mine.size() >= MAX_BOULDERS) {
            GlobalPos old = mine.removeFirst();
            ServerLevel l = level.getServer().getLevel(old.dimension());
            if (l != null && l.getBlockState(old.pos()).is(StoneGeo.BOULDER.get())) l.removeBlock(old.pos(), false);
        }
        level.setBlockAndUpdate(pos, boulder);
        mine.addLast(GlobalPos.of(level.dimension(), pos));
        burst(level, pos);
        hurtAround(level, player, pos, 1.5, 4.0F);
        return true;
    }

    private void spikes(ServerLevel level, Player player, BlockPos pos) {
        level.removeBlock(pos, false);
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 0, 1))) {
            burst(level, p);
        }
        hurtAround(level, player, pos, 2.0, 9.0F);
    }

    private void hurtAround(ServerLevel level, Player player, BlockPos pos, double radius, float damage) {
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(pos).inflate(radius), e -> e != player && e.isAlive())) {
            if (target.hurt(level.damageSources().indirectMagic(player, player), damage)) {
                target.knockback(0.8, pos.getX() + 0.5 - target.getX(), pos.getZ() + 0.5 - target.getZ());
                target.hurtMarked = true;
            }
        }
    }

    private void burst(ServerLevel level, BlockPos pos) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()),
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 30, 0.3, 0.5, 0.3, 0.1);
        level.playSound(null, pos, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
    }
}
