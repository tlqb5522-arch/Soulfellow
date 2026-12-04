package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.Soulfellow;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDefinition;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.core.Direction;

// Lớp mô hình riêng của Companion: như mô hình người chơi (tay rộng) nhưng tay và chân chia đôi,
// có khớp khuỷu tay và đầu gối để quỳ một gối cho thật. Da (skin) vẫn dùng đúng ô UV của người chơi:
// nửa trên lấy nửa trên ô cạnh, nửa dưới lấy nửa dưới, đáy bàn chân / bàn tay lấy đúng ô đáy.
// Giáp cũng chia đôi theo cách đó để ống quần, giày gập theo đầu gối.
public final class SoulfellowModelLayers {
    public static final ModelLayerLocation BODY = new ModelLayerLocation(Soulfellow.id("soulfellow"), "main");
    public static final ArmorModelSet<ModelLayerLocation> ARMOR = new ArmorModelSet<>(
            new ModelLayerLocation(Soulfellow.id("soulfellow"), "helmet"),
            new ModelLayerLocation(Soulfellow.id("soulfellow"), "chestplate"),
            new ModelLayerLocation(Soulfellow.id("soulfellow"), "leggings"),
            new ModelLayerLocation(Soulfellow.id("soulfellow"), "boots"));

    public static final ModelLayerLocation CAPE = new ModelLayerLocation(Soulfellow.id("soulfellow"), "cape");

    // Áo choàng chia CAPE_SEGMENTS đoạn nối nhau (mỗi đoạn là con của đoạn trên) để gập mềm như vải.
    public static final int CAPE_SEGMENTS = 4;
    public static final String CAPE_PART = "cape_";
    private static final int CAPE_SEGMENT_HEIGHT = 16 / CAPE_SEGMENTS;

    // Tên phần con mới (mô hình gắn vào lúc dựng).
    public static final String RIGHT_FOREARM = "right_forearm";
    public static final String LEFT_FOREARM = "left_forearm";
    public static final String RIGHT_SHIN = "right_shin";
    public static final String LEFT_SHIN = "left_shin";

    // Như LayerDefinitions của game: giáp ngoài 1.0, giáp trong (quần) 0.5; chân giáp nhỏ lại 0.1; lớp ngoài của da 0.25.
    private static final float OUTER_ARMOR = 1.0F;
    private static final float INNER_ARMOR = 0.5F;
    private static final float ARMOR_LEG_SHRINK = -0.1F;
    private static final float OVERLAY = 0.25F;
    private static final int HALF = 6;   // tay, chân dài 12 pixel, chia 6 + 6
    private static final int WIDTH = 4;     // chỉ dùng tay rộng
    private static final int DEPTH = 4;

    // Trục y của mô hình hướng xuống, nên nhãn mặt của ModelPart.Cube ngược với nhìn thấy:
    // Direction.DOWN là mặt TRÊN (ô UV u+d, v), Direction.UP là mặt DƯỚI (ô UV u+d+w, v).
    private static final Direction TOP_FACE = Direction.DOWN;
    private static final Direction BOTTOM_FACE = Direction.UP;
    private static final Set<Direction> NO_BOTTOM = EnumSet.complementOf(EnumSet.of(BOTTOM_FACE));
    private static final Set<Direction> SIDES = EnumSet.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);
    private static final Set<Direction> SIDES_AND_TOP = EnumSet.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, TOP_FACE);
    private static final Set<Direction> BOTTOM = EnumSet.of(BOTTOM_FACE);

    private SoulfellowModelLayers() {
    }

    // ---------- Thân (64x64, như PlayerModel.createMesh tay rộng) ----------

    public static LayerDefinition createBodyLayer() {
        return LayerDefinition.create(createBodyLayerMesh(), 64, 64);
    }

    private static MeshDefinition createBodyLayerMesh() {
        MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
        PartDefinition root = mesh.getRoot();

        PartDefinition rightArm = limb(root, "right_arm", RIGHT_FOREARM, 40, 16, -3.0F, -2.0F, 0.0F, false, PartPose.offset(-5.0F, 2.0F, 0.0F));
        overlay(rightArm, "right_sleeve", RIGHT_FOREARM, 40, 32, -3.0F, -2.0F);
        PartDefinition leftArm = limb(root, "left_arm", LEFT_FOREARM, 32, 48, -1.0F, -2.0F, 0.0F, false, PartPose.offset(5.0F, 2.0F, 0.0F));
        overlay(leftArm, "left_sleeve", LEFT_FOREARM, 48, 48, -1.0F, -2.0F);

        PartDefinition rightLeg = limb(root, "right_leg", RIGHT_SHIN, 0, 16, -2.0F, 0.0F, 0.0F, false, PartPose.offset(-1.9F, 12.0F, 0.0F));
        overlay(rightLeg, "right_pants", RIGHT_SHIN, 0, 32, -2.0F, 0.0F);
        PartDefinition leftLeg = limb(root, "left_leg", LEFT_SHIN, 16, 48, -2.0F, 0.0F, 0.0F, false, PartPose.offset(1.9F, 12.0F, 0.0F));
        overlay(leftLeg, "left_pants", LEFT_SHIN, 0, 48, -2.0F, 0.0F);
        return mesh;
    }

    // ---------- Áo choàng (64x32, bố cục ô UV như áo choàng người chơi) ----------

    // Giữ nguyên khung xương của thân (để tư thế quỳ, đổ người đúng như mô hình chính) nhưng bỏ hết khối,
    // rồi treo áo choàng vào lưng. Như PlayerCapeModel: áo xoay 180 độ quanh trục dọc để mặt (1, 1) của texture quay ra ngoài.
    // Đoạn thứ i dùng ô (0, 4i): bốn mặt bên lấy đúng hàng 1 + 4i của hình áo; chỉ đoạn đầu có mặt trên,
    // mặt đáy là khối dẹt dùng đúng ô đáy (11, 0) của cả áo. Trục xoay ở giữa bề dày áo cho chỗ gập khít hơn.
    public static LayerDefinition createCapeLayer() {
        MeshDefinition mesh = createBodyLayerMesh();
        PartDefinition root = mesh.getRoot().clearRecursively();
        PartDefinition parent = root.getChild("body");
        for (int i = 0; i < CAPE_SEGMENTS; i++) {
            Set<Direction> faces = i == 0 ? SIDES_AND_TOP : SIDES;
            Cubes cubes = new Cubes().add(new CubeDefinition(null, 0, CAPE_SEGMENT_HEIGHT * i,
                    -5.0F, 0.0F, -0.5F, 10, CAPE_SEGMENT_HEIGHT, 1,
                    CubeDeformation.NONE, false, 1.0F, 1.0F, faces));
            if (i == CAPE_SEGMENTS - 1) {
                cubes.add(new CubeDefinition(null, 0, 0, -5.0F, CAPE_SEGMENT_HEIGHT, -0.5F, 10, 0, 1,
                        CubeDeformation.NONE, false, 1.0F, 1.0F, BOTTOM));
            }
            PartPose pose = i == 0
                    ? PartPose.offsetAndRotation(0.0F, 0.0F, 2.5F, 0.0F, (float) Math.PI, 0.0F)
                    : PartPose.offset(0.0F, CAPE_SEGMENT_HEIGHT, 0.0F);
            parent = parent.addOrReplaceChild(CAPE_PART + i, cubes, pose);
        }
        return LayerDefinition.create(mesh, 64, 32);
    }

    // ---------- Giáp (64x32, như HumanoidModel.createArmorMeshSet) ----------

    public static ArmorModelSet<LayerDefinition> createArmorLayers() {
        MeshDefinition head = armorMesh(OUTER_ARMOR);
        head.getRoot().retainPartsAndChildren(Set.of("head"));
        MeshDefinition chest = armorMesh(OUTER_ARMOR);
        chest.getRoot().retainPartsAndChildren(Set.of("body", "left_arm", "right_arm"));
        MeshDefinition legs = armorMesh(INNER_ARMOR);
        legs.getRoot().retainPartsAndChildren(Set.of("left_leg", "right_leg", "body"));
        MeshDefinition feet = armorMesh(OUTER_ARMOR);
        feet.getRoot().retainPartsAndChildren(Set.of("left_leg", "right_leg"));
        return new ArmorModelSet<>(head, chest, legs, feet).map(mesh -> LayerDefinition.create(mesh, 64, 32));
    }

    private static MeshDefinition armorMesh(float grow) {
        MeshDefinition mesh = HumanoidModel.createMesh(new CubeDeformation(grow), 0.0F);
        PartDefinition root = mesh.getRoot();
        limb(root, "right_arm", RIGHT_FOREARM, 40, 16, -3.0F, -2.0F, grow, false, PartPose.offset(-5.0F, 2.0F, 0.0F));
        limb(root, "left_arm", LEFT_FOREARM, 40, 16, -1.0F, -2.0F, grow, true, PartPose.offset(5.0F, 2.0F, 0.0F));
        // Chân giáp hơi nhỏ lại 0.1 như createBaseArmorMesh của game, để quần không đè lên áo.
        float legGrow = grow + ARMOR_LEG_SHRINK;
        limb(root, "right_leg", RIGHT_SHIN, 0, 16, -2.0F, 0.0F, legGrow, false, PartPose.offset(-1.9F, 12.0F, 0.0F));
        limb(root, "left_leg", LEFT_SHIN, 0, 16, -2.0F, 0.0F, legGrow, true, PartPose.offset(1.9F, 12.0F, 0.0F));
        return mesh;
    }

    // ---------- Chia đôi một chi ----------

    // Nửa trên là phần gốc (giữ tên cũ để HumanoidModel tìm thấy), nửa dưới là phần con xoay quanh khớp.
    // Ô UV: nửa trên dùng (u, v), bỏ mặt đáy; nửa dưới dùng (u, v + 6) cho bốn mặt bên và mặt trên
    // (mặt trên lấp chỗ hở ở khớp khi gập), còn mặt đáy là một khối dẹt dùng đúng ô đáy (u, v) của cả chi.
    // Phần phình (grow, của lớp ngoài và giáp) theo chiều dọc chỉ đặt ở đầu xa khớp: hai nửa gặp nhau đúng ở khớp,
    // không chồng lên nhau, nên không có hai mặt trùng chỗ gây nhấp nháy (z-fighting).
    // Giáp (grow > 0) không có mặt trên ở khớp: ô UV đó của giáp có màu, sẽ thành một tấm thừa lòi ra ở khuỷu, gối.
    private static PartDefinition limb(PartDefinition parent, String name, String lowerName, int u, int v,
                                       float x0, float y0, float grow, boolean mirror, PartPose pose) {
        PartDefinition upper = parent.addOrReplaceChild(name,
                new Cubes().add(upperCube(u, v, x0, y0, grow, mirror, NO_BOTTOM)), pose);
        upper.addOrReplaceChild(lowerName,
                new Cubes()
                        .add(lowerCube(u, v + HALF, x0, grow, mirror, grow > 0.0F ? SIDES : SIDES_AND_TOP))
                        .add(bottomCube(u, v, x0, grow, mirror)),
                PartPose.offset(0.0F, y0 + HALF, 0.0F));
        return upper;
    }

    // Lớp ngoài (tay áo, ống quần): chia đôi y như chi, nửa dưới là con của khớp dưới.
    private static void overlay(PartDefinition upper, String name, String lowerName, int u, int v, float x0, float y0) {
        upper.addOrReplaceChild(name, new Cubes().add(upperCube(u, v, x0, y0, OVERLAY, false, NO_BOTTOM)), PartPose.ZERO);
        upper.getChild(lowerName).addOrReplaceChild(name + "_lower",
                new Cubes()
                        .add(lowerCube(u, v + HALF, x0, OVERLAY, false, SIDES))
                        .add(bottomCube(u, v, x0, OVERLAY, false)),
                PartPose.ZERO);
    }

    // Nửa trên: phình đủ ở trên (y0 - grow), đáy dừng đúng ở khớp (y0 + 6).
    private static CubeDefinition upperCube(int u, int v, float x0, float y0, float grow, boolean mirror, Set<Direction> faces) {
        return new CubeDefinition(null, u, v, x0, y0 - grow / 2.0F, -2.0F, WIDTH, HALF, DEPTH,
                new CubeDeformation(grow, grow / 2.0F, grow), mirror, 1.0F, 1.0F, faces);
    }

    // Nửa dưới: đỉnh ở đúng khớp (0), phình đủ ở dưới (6 + grow).
    private static CubeDefinition lowerCube(int u, int v, float x0, float grow, boolean mirror, Set<Direction> faces) {
        return new CubeDefinition(null, u, v, x0, grow / 2.0F, -2.0F, WIDTH, HALF, DEPTH,
                new CubeDeformation(grow, grow / 2.0F, grow), mirror, 1.0F, 1.0F, faces);
    }

    // Mặt đáy bàn tay / bàn chân: khối dẹt ở y = 6, chỉ vẽ mặt dưới, trùng đúng đáy của nửa dưới (6 + grow).
    private static CubeDefinition bottomCube(int u, int v, float x0, float grow, boolean mirror) {
        return new CubeDefinition(null, u, v, x0, HALF, -2.0F, WIDTH, 0, DEPTH,
                new CubeDeformation(grow), mirror, 1.0F, 1.0F, BOTTOM);
    }

    // CubeListBuilder không có hàm vừa co giãn (deformation) vừa ẩn mặt, nên tự đưa danh sách khối.
    private static final class Cubes extends CubeListBuilder {
        private final List<CubeDefinition> list = new ArrayList<>();

        Cubes add(CubeDefinition cube) {
            list.add(cube);
            return this;
        }

        @Override
        public List<CubeDefinition> getCubes() {
            return List.copyOf(list);
        }
    }
}
