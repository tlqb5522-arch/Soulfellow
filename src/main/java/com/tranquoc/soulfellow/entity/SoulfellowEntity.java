package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.ai.CompanionFollowGoal;
import com.tranquoc.soulfellow.ai.StayGoal;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.control.CompanionController;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class SoulfellowEntity extends PathfinderMob {

    // Tăng số này mỗi khi đổi format dữ liệu.
    public static final int DATA_VERSION = 1;

    private UUID companionId = UUID.randomUUID();
    private UUID ownerUuid;            // null = chưa có chủ
    private int generation = 1;
    private Command command = Command.STAY;

    private final CompanionController controller;

    public SoulfellowEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.controller = new CompanionController(this);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new StayGoal(this));
        this.goalSelector.addGoal(2, new CompanionFollowGoal(this, 1.0, 6.0F, 3.0F));
        this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            controller.tick();
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    // ---------- Tương tác tạm thời (Bell sẽ thay ở Bước 6) ----------

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) {
            return super.mobInteract(player, hand);
        }
        if (this.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (ownerUuid == null) {
            ownerUuid = player.getUUID();
            command = Command.FOLLOW;
            player.sendOverlayMessage(Component.literal("Soulfellow is now yours. Following you."));
            return InteractionResult.SUCCESS;
        }

        if (!ownerUuid.equals(player.getUUID())) {
            player.sendOverlayMessage(Component.literal("This Soulfellow already has an owner."));
            return InteractionResult.SUCCESS;
        }

        if (player.isShiftKeyDown()) {
            command = (command == Command.FOLLOW) ? Command.STAY : Command.FOLLOW;
            this.getNavigation().stop();
            String text = (command == Command.FOLLOW) ? "Following you." : "Staying here.";
            player.sendOverlayMessage(Component.literal(text));
        } else {
            player.sendOverlayMessage(Component.literal("Command: " + command));
        }
        return InteractionResult.SUCCESS;
    }

    // ---------- Lưu / đọc dữ liệu ----------

    @Override
    protected void addAdditionalSaveData(final ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("DataVersion", DATA_VERSION);
        output.store("CompanionId", UUIDUtil.CODEC, companionId);
        if (ownerUuid != null) {
            output.store("Owner", UUIDUtil.CODEC, ownerUuid);
        }
        output.putInt("Generation", generation);
        output.putString("Command", command.name());
    }

    @Override
    protected void readAdditionalSaveData(final ValueInput input) {
        super.readAdditionalSaveData(input);
        int version = input.getIntOr("DataVersion", 0);
        if (version > DATA_VERSION) {
            Soulfellow.LOGGER.warn("Soulfellow data version {} is newer than mod version {}", version, DATA_VERSION);
        }
        companionId = input.read("CompanionId", UUIDUtil.CODEC).orElse(companionId);
        ownerUuid = input.read("Owner", UUIDUtil.CODEC).orElse(null);
        generation = input.getIntOr("Generation", 1);
        command = Command.fromName(input.getStringOr("Command", "STAY"));
        this.setPersistenceRequired();
    }

    // ---------- Truy cập ----------

    public Command getCommand() {
        return command;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public Player getOwnerPlayer() {
        return ownerUuid == null ? null : this.level().getPlayerByUUID(ownerUuid);
    }
}