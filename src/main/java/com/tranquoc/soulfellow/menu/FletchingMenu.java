package com.tranquoc.soulfellow.menu;

import com.tranquoc.soulfellow.mc.McSlot;
import com.tranquoc.soulfellow.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

// Beta 1: giao diện riêng của mod ở Bàn làm tên (game gốc bấm vào không mở gì).
// Ô đầu tên (Đá lửa / Bụi đá phát sáng), ô thân (Que / Mũi tên), ô đuôi (Lông vũ):
//   1 Đá lửa + 1 Que + 1 Lông vũ → 8 Mũi tên (Thợ làm tên của com cũng làm vậy);
//   4 Bụi đá phát sáng + 1 Mũi tên → 2 Mũi tên phát sáng.
// Làm theo StonecutterMenu của game: lấy kết quả thì trừ nguyên liệu, Shift + bấm thì làm liên tục.
public class FletchingMenu extends AbstractContainerMenu {
    public static final int HEAD_SLOT = 0;
    public static final int SHAFT_SLOT = 1;
    public static final int TAIL_SLOT = 2;
    public static final int RESULT_SLOT = 3;
    private static final int INV_SLOT_START = 4;
    private static final int INV_SLOT_END = 31;
    private static final int USE_ROW_SLOT_END = 40;
    public static final int ARROWS_PER_CRAFT = 8;
    public static final int SPECTRAL_PER_CRAFT = 2;
    public static final int GLOWSTONE_PER_CRAFT = 4;

    private final ContainerLevelAccess access;
    private long lastSoundTime;
    public final Container inputs = new SimpleContainer(3) {
        @Override
        public void setChanged() {
            super.setChanged();
            FletchingMenu.this.slotsChanged(this);
        }
    };
    private final ResultContainer result = new ResultContainer();

    public FletchingMenu(final int containerId, final Inventory inventory) {
        this(containerId, inventory, ContainerLevelAccess.NULL);
    }

    public FletchingMenu(final int containerId, final Inventory inventory, final ContainerLevelAccess access) {
        super(ModMenus.FLETCHING, containerId);
        this.access = access;
        this.addSlot(new McSlot(this.inputs, HEAD_SLOT, 30, 35, McSlot.Kind.INPUT) {
            @Override
            public boolean mayPlace(final ItemStack stack) {
                return isHead(stack);
            }
        });
        this.addSlot(new McSlot(this.inputs, SHAFT_SLOT, 48, 35, McSlot.Kind.INPUT) {
            @Override
            public boolean mayPlace(final ItemStack stack) {
                return isShaft(stack);
            }
        });
        this.addSlot(new McSlot(this.inputs, TAIL_SLOT, 66, 35, McSlot.Kind.INPUT) {
            @Override
            public boolean mayPlace(final ItemStack stack) {
                return isTail(stack);
            }
        });
        this.addSlot(new McSlot(this.result, 0, 124, 35, McSlot.Kind.RESULT) {
            @Override
            public boolean mayPlace(final ItemStack stack) {
                return false;
            }

            @Override
            public void onTake(final Player player, final ItemStack carried) {
                carried.onCraftedBy(player, carried.getCount());
                FletchingMenu.this.consumeInputs();
                FletchingMenu.this.access.execute((level, pos) -> {
                    long time = level.getGameTime();
                    if (FletchingMenu.this.lastSoundTime != time) {
                        level.playSound(null, pos, SoundEvents.VILLAGER_WORK_FLETCHER, SoundSource.BLOCKS, 1.0F, 1.0F);
                        FletchingMenu.this.lastSoundTime = time;
                    }
                });
                super.onTake(player, carried);
            }
        });
        this.addStandardInventorySlots(inventory, 8, 84);
    }

    // Mở giao diện khi bấm chuột phải vào Bàn làm tên (Fabric UseBlockCallback).
    // Ngồi xổm mà cầm đồ thì để game đặt khối như với Bàn chế tạo.
    public static InteractionResult onUseBlock(final Player player, final Level level, final InteractionHand hand, final BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (player.isSpectator() || !level.getBlockState(pos).is(Blocks.FLETCHING_TABLE)) {
            return InteractionResult.PASS;
        }
        if (player.isSecondaryUseActive() && (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty())) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            player.openMenu(new SimpleMenuProvider(
                    (containerId, inventory, p) -> new FletchingMenu(containerId, inventory, ContainerLevelAccess.create(level, pos)),
                    Component.translatable("block.minecraft.fletching_table")));
        }
        return InteractionResult.SUCCESS;
    }

    public static boolean isHead(final ItemStack stack) {
        return stack.is(Items.FLINT) || stack.is(Items.GLOWSTONE_DUST);
    }

    public static boolean isShaft(final ItemStack stack) {
        return stack.is(Items.STICK) || stack.is(Items.ARROW);
    }

    public static boolean isTail(final ItemStack stack) {
        return stack.is(Items.FEATHER);
    }

    // Kết quả theo nguyên liệu đang đặt.
    public static ItemStack craft(final ItemStack head, final ItemStack shaft, final ItemStack tail) {
        if (head.is(Items.FLINT) && shaft.is(Items.STICK) && tail.is(Items.FEATHER)) {
            return new ItemStack(Items.ARROW, ARROWS_PER_CRAFT);
        }
        if (head.is(Items.GLOWSTONE_DUST) && head.getCount() >= GLOWSTONE_PER_CRAFT && shaft.is(Items.ARROW) && tail.isEmpty()) {
            return new ItemStack(Items.SPECTRAL_ARROW, SPECTRAL_PER_CRAFT);
        }
        return ItemStack.EMPTY;
    }

    private void consumeInputs() {
        ItemStack made = craft(this.inputs.getItem(HEAD_SLOT), this.inputs.getItem(SHAFT_SLOT), this.inputs.getItem(TAIL_SLOT));
        if (made.is(Items.ARROW)) {
            this.inputs.removeItem(HEAD_SLOT, 1);
            this.inputs.removeItem(SHAFT_SLOT, 1);
            this.inputs.removeItem(TAIL_SLOT, 1);
        } else if (made.is(Items.SPECTRAL_ARROW)) {
            this.inputs.removeItem(HEAD_SLOT, GLOWSTONE_PER_CRAFT);
            this.inputs.removeItem(SHAFT_SLOT, 1);
        }
    }

    @Override
    public void slotsChanged(final Container container) {
        super.slotsChanged(container);
        if (container == this.inputs) {
            this.result.setItem(0, craft(this.inputs.getItem(HEAD_SLOT), this.inputs.getItem(SHAFT_SLOT), this.inputs.getItem(TAIL_SLOT)));
            this.broadcastChanges();
        }
    }

    @Override
    public boolean stillValid(final Player player) {
        return stillValid(this.access, player, Blocks.FLETCHING_TABLE);
    }

    @Override
    public boolean canTakeItemForPickAll(final ItemStack carried, final Slot target) {
        return target.container != this.result && super.canTakeItemForPickAll(carried, target);
    }

    @Override
    public ItemStack quickMoveStack(final Player player, final int slotIndex) {
        Slot slot = this.slots.get(slotIndex);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack clicked = stack.copy();
        if (slotIndex == RESULT_SLOT) {
            if (!this.moveItemStackTo(stack, INV_SLOT_START, USE_ROW_SLOT_END, true)) {
                return ItemStack.EMPTY;
            }
            slot.onQuickCraft(stack, clicked);
        } else if (slotIndex < RESULT_SLOT) {
            if (!this.moveItemStackTo(stack, INV_SLOT_START, USE_ROW_SLOT_END, false)) {
                return ItemStack.EMPTY;
            }
        } else if (isHead(stack)) {
            if (!this.moveItemStackTo(stack, HEAD_SLOT, HEAD_SLOT + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (isShaft(stack)) {
            if (!this.moveItemStackTo(stack, SHAFT_SLOT, SHAFT_SLOT + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (isTail(stack)) {
            if (!this.moveItemStackTo(stack, TAIL_SLOT, TAIL_SLOT + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (slotIndex < INV_SLOT_END) {
            if (!this.moveItemStackTo(stack, INV_SLOT_END, USE_ROW_SLOT_END, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackTo(stack, INV_SLOT_START, INV_SLOT_END, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == clicked.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return clicked;
    }

    @Override
    public void removed(final Player player) {
        super.removed(player);
        this.result.removeItemNoUpdate(0);
        this.access.execute((level, pos) -> this.clearContainer(player, this.inputs));
    }
}
