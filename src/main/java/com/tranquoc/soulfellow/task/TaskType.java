package com.tranquoc.soulfellow.task;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;

// Loại Task: mã lưu (không đổi sau khi phát hành), phiên bản dữ liệu (tăng khi đổi cấu trúc lưu), Codec, cách tạo mới.
// Bản lưu có phiên bản mới hơn mod đang chạy (mod bị hạ phiên bản) thì Task đó bị bỏ qua, không làm hỏng com.
public record TaskType<T extends CompanionTask>(String id, int version, Codec<T> codec, Supplier<T> factory) {
}
