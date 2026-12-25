package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.mc.McBlockEntity;
import com.tranquoc.soulfellow.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Vạc thuốc: nhớ loại thuốc đang đựng (mức thuốc nằm ở trạng thái khối).
public class PotionCauldronBlockEntity extends McBlockEntity {
    private PotionContents contents = PotionContents.EMPTY;

    public PotionCauldronBlockEntity(final BlockPos pos, final BlockState state) {
        super(ModBlocks.POTION_CAULDRON_ENTITY, pos, state);
    }

    public PotionContents getContents() {
        return contents;
    }

    public void setContents(PotionContents contents) {
        this.contents = contents;
        this.setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.getBlockPos(), this.getBlockState(), this.getBlockState(), 3);
        }
    }

    @Override
    protected void loadAdditional(final ValueInput input) {
        super.loadAdditional(input);
        this.contents = input.read("Potion", PotionContents.CODEC).orElse(PotionContents.EMPTY);
        if (this.level != null && this.level.isClientSide()) {
            // Màu thuốc tới sau trạng thái khối: vẽ lại khối cho đúng màu.
            this.level.sendBlockUpdated(this.getBlockPos(), this.getBlockState(), this.getBlockState(), 8);
        }
    }

    @Override
    protected void saveAdditional(final ValueOutput output) {
        super.saveAdditional(output);
        output.store("Potion", PotionContents.CODEC, this.contents);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void writeUpdateTag(final ValueOutput output) {
        output.store("Potion", PotionContents.CODEC, this.contents);
    }
}
