// LỚP TƯƠNG THÍCH PHIÊN BẢN MINECRAFT.
// Mọi API khác nhau giữa các bản Minecraft được gom vào gói này (và client/mc). Code tính năng chỉ gọi qua đây.
// Mỗi nhánh giữ bản riêng: master = 26.3, port-26.4 = 26.4. Tên lớp và chữ ký hàm phải GIỐNG NHAU ở hai nhánh,
// chỉ phần ruột khác. .gitattributes đánh dấu thư mục này "merge=ours" nên merge master vào nhánh port không đè bản 26.4.
// Thêm hàm mới ở master -> nhánh port báo thiếu hàm khi build -> viết bản 26.4 của đúng hàm đó.
package com.tranquoc.soulfellow.mc;
