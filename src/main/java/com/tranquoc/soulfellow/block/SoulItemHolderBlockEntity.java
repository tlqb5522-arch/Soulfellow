package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.mc.McBlockEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.slf4j.Logger;

// A4c1: khối giữ một món đồ và hiện nó lơ lửng (Bàn tế giữ Vòng liên kết, Bệ hiến tế giữ đồ hiến tế).
// Đồng bộ xuống client như Lửa trại (getUpdateTag / getUpdatePacket), phá khối thì rơi đồ.
public abstract class SoulItemHolderBlockEntity extends McBlockEntity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private ItemStack item = ItemStack.EMPTY;

    protected SoulItemHolderBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public ItemStack getItem() {
        return item;
    }

    public boolean isEmpty() {
        return item.isEmpty();
    }

    public void setItem(ItemStack stack) {
        this.item = stack;
        markUpdated();
    }

    public ItemStack takeItem() {
        ItemStack taken = this.item;
        this.item = ItemStack.EMPTY;
        markUpdated();
        return taken;
    }

    protected void markUpdated() {
        this.setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.getBlockPos(), this.getBlockState(), this.getBlockState(), 3);
        }
    }

    @Override
    protected void loadAdditional(final ValueInput input) {
        super.loadAdditional(input);
        this.item = input.read("Item", ItemStack.CODEC).orElse(ItemStack.EMPTY);
    }

    @Override
    protected void saveAdditional(final ValueOutput output) {
        super.saveAdditional(output);
        if (!this.item.isEmpty()) {
            output.store("Item", ItemStack.CODEC, this.item);
        }
    }

    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // Gửi món đồ đang giữ xuống client (McBlockEntity.getUpdateTag).
    @Override
    protected void writeUpdateTag(final ValueOutput output) {
        if (!this.item.isEmpty()) {
            output.store("Item", ItemStack.CODEC, this.item);
        }
    }

    @Override
    public void preRemoveSideEffects(final BlockPos pos, final BlockState state) {
        if (this.level != null && !this.item.isEmpty()) {
            Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, this.item);
        }
    }
}
