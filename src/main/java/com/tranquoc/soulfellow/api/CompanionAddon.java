package com.tranquoc.soulfellow.api;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Điểm móc cho mod cài thêm (vd. Soulfellow Extras: khát nước, thân nhiệt, mùa vụ) vào bạn đồng hành.
// Đăng ký bằng SoulfellowAddons.register(...) trong onInitialize. Không có mod nào móc vào thì bạn đồng hành
// chơi đúng như vanilla. Mọi hàm đều có sẵn mặc định "không làm gì".
public interface CompanionAddon {
    // Thêm việc (goal) cho bạn đồng hành; gọi lúc tạo thực thể.
    default void registerGoals(SoulfellowEntity companion, GoalSelector goals) {
    }

    // Mỗi tick ở server, sau phần đói.
    default void tick(SoulfellowEntity companion, ServerLevel level) {
    }

    // Bạn đồng hành vừa ăn / uống xong một món (bản sao món đó).
    default void onConsumed(SoulfellowEntity companion, ItemStack consumed) {
    }

    // Ô túi đồ nên uống ngay lúc yên ổn (CompanionEatGoal); -1 = không có.
    default int drinkSlot(SoulfellowEntity companion) {
        return -1;
    }

    // Đồ muốn nhặt dù bình thường không nhặt (vd. Chai nước).
    default boolean wantsItem(SoulfellowEntity companion, ItemStack stack) {
        return false;
    }

    // Đồ bạn đồng hành nên bỏ Lò nung (không phải Lò luyện kim) khi rảnh (vd. Chai nước bẩn).
    default boolean isFurnaceInput(SoulfellowEntity companion, ItemStack stack) {
        return false;
    }

    default void save(SoulfellowEntity companion, ValueOutput output) {
    }

    default void load(SoulfellowEntity companion, ValueInput input) {
    }

    // Số gửi xuống client cho HUD (SoulfellowEntity.HUD_SLOTS ô, Integer.MIN_VALUE = không hiện).
    default void syncHud(SoulfellowEntity companion, int[] slots) {
    }

    // Trò chuyện: mỗi giây khi chủ ở gần, ở Thế giới chính (CompanionTalk); nói bằng companion.getTalk().event(...).
    default void talkTick(SoulfellowEntity companion, ServerLevel level) {
    }

    // Thêm vào phần "Place: ..." gửi chat AI (vd. ", season spring").
    default void describePlace(SoulfellowEntity companion, ServerLevel level, StringBuilder place) {
    }

    // /companion admin reload.
    default void reloadConfig() {
    }
}
