package com.tranquoc.soulfellow.test;

import com.tranquoc.soulfellow.ai.CombatStyle;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.block.SoulAltarBlockEntity;
import com.tranquoc.soulfellow.block.SoulPedestalBlock;
import com.tranquoc.soulfellow.block.SoulPedestalBlockEntity;
import com.tranquoc.soulfellow.block.SoulRitual;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.registry.ModComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import com.tranquoc.soulfellow.registry.ModBlocks;
import com.tranquoc.soulfellow.ai.CompanionEatGoal;
import com.tranquoc.soulfellow.ai.TrapAwareness;
import com.tranquoc.soulfellow.ai.CompanionTargetRules;
import net.minecraft.world.entity.Mob;
import com.tranquoc.soulfellow.ai.CreeperTactics;
import com.tranquoc.soulfellow.ai.RangedCombat;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitLevel;
import com.tranquoc.soulfellow.personality.TraitView;
import com.tranquoc.soulfellow.personality.SurvivalStyle;
import com.tranquoc.soulfellow.entity.CompanionHunger;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.knowledge.FoodTaste;
import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.menu.SoulfellowMenu;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.RecordState;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonManager;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

// Các bài test cổng Prototype: lưu dữ liệu, chống nhân bản, người lạ không điều khiển được.
public class SoulfellowGameTest {

    // Các bài thử chạy chung một thế giới. Trời tối (đêm, giông) thì bạn đồng hành nghỉ làm, bài về nghề trượt oan:
    // giữ thế giới thử luôn ban ngày, quang đãng.
    static {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            var level = server.overworld();
            if (!level.isDarkOutside()) {
                return;
            }
            System.out.println("[Soulfellow test] Dark: " + sky(level));
            server.setWeatherParameters(12000, 0, false, false);
            level.setRainLevel(0.0F);
            level.setThunderLevel(0.0F);
            long clock = level.getOverworldClockTime();
            server.clockManager().setTotalTicks(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_CLOCK)
                    .getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD), clock - Math.floorMod(clock, 24000L) + 3000L);
        });
    }

    private static String sky(net.minecraft.server.level.ServerLevel level) {
        return "clock=" + level.getOverworldClockTime() + " darken=" + level.getSkyDarken() + " rain=" + level.getRainLevel(1.0F)
                + " thunder=" + level.getThunderLevel(1.0F);
    }

    // ---------- Tiện ích ----------

    private static CompanionRegistry registry(GameTestHelper helper) {
        return CompanionRegistry.get(helper.getLevel().getServer());
    }

    // Đặt sàn đá dưới khu test để Companion không rơi.
    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 4; x++) {
            for (int z = 0; z < 4; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
    }

    // Companion đứng yên (không có AI) đã có chủ, để test không bị hành vi di chuyển làm nhiễu.
    private static SoulfellowEntity ownedCompanion(GameTestHelper helper, Player owner) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        companion.bindTo(owner);
        Vec3 at = companion.position();
        owner.setPos(at.x + 1.0, at.y, at.z);
        return companion;
    }

    private static int countBag(SoulfellowEntity c, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < c.getBag().getContainerSize(); i++) {
            if (c.getBag().getItem(i).is(item)) {
                n += c.getBag().getItem(i).getCount();
            }
        }
        return n;
    }

    private static CompoundTag save(GameTestHelper helper, SoulfellowEntity entity) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
    }

    private static SoulfellowEntity loadCopy(GameTestHelper helper, CompoundTag tag) {
        SoulfellowEntity copy = ModEntities.SOULFELLOW.create(helper.getLevel(), EntitySpawnReason.LOAD);
        copy.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
        return copy;
    }

    // ---------- Khung ----------

    @GameTest
    public void frameworkWorks(GameTestHelper helper) {
        helper.setBlock(0, 1, 0, Blocks.STONE);
        helper.assertBlockPresent(Blocks.STONE, 0, 1, 0);
        helper.succeed();
    }

    // ---------- Sổ đăng ký ----------

    @GameTest
    public void registersOnFirstTick(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        helper.succeedWhen(() -> {
            CompanionRecord record = registry(helper).getRecord(companion.getCompanionId());
            helper.assertTrue(record != null, "Companion was not registered");
            helper.assertTrue(record.state() == RecordState.LOADED, "Record state should be LOADED");
            helper.assertTrue(registry(helper).findLoaded(helper.getLevel().getServer(), companion.getCompanionId()) == companion,
                    "findLoaded should return the companion");
        });
    }

    // ---------- Lưu / đọc ----------

    @GameTest
    public void saveLoadKeepsEverything(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity original = ownedCompanion(helper, owner);
        original.setBondTier(4);
        original.setShowBracelet(false);
        original.setStance(Stance.DEFENSIVE);
        original.getBag().setItem(5, new ItemStack(Items.DIAMOND, 7));

        SoulfellowEntity copy = loadCopy(helper, save(helper, original));

        helper.assertValueEqual(copy.getCompanionId(), original.getCompanionId(), "companionId");
        helper.assertValueEqual(copy.getOwnerUuid(), owner.getUUID(), "owner");
        helper.assertValueEqual(copy.getBondTier(), 4, "bond tier");
        helper.assertValueEqual(copy.isShowBracelet(), false, "show bracelet");
        helper.assertValueEqual(copy.getStance(), Stance.DEFENSIVE, "stance");
        helper.assertValueEqual(copy.getSkin(), original.getSkin(), "skin");
        helper.assertValueEqual(copy.getGender(), original.getGender(), "gender");
        helper.assertValueEqual(copy.getTraits(), original.getTraits(), "traits");
        helper.assertValueEqual(copy.getAffinity(), original.getAffinity(), "affinity");
        helper.assertTrue(copy.getBag().getItem(5).is(Items.DIAMOND) && copy.getBag().getItem(5).getCount() == 7,
                "Bag slot 5 should hold 7 diamonds");
        helper.succeed();
    }

    @GameTest
    public void newerDataVersionIsQuarantined(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity original = ownedCompanion(helper, owner);
        CompoundTag tag = save(helper, original);
        tag.putInt("DataVersion", 99);

        SoulfellowEntity copy = loadCopy(helper, tag);
        helper.assertTrue(copy.isQuarantined(), "Data version 99 should be quarantined");
        helper.succeed();
    }

    // ---------- Chống nhân bản ----------

    @GameTest
    public void duplicateCopyIsRemoved(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity original = ownedCompanion(helper, owner);

        // Chờ bản gốc trình diện với sổ đăng ký, rồi thả một bản sao cùng CompanionId vào thế giới.
        helper.runAfterDelay(5, () -> {
            SoulfellowEntity copy = loadCopy(helper, save(helper, original));
            copy.setUUID(UUID.randomUUID());
            Vec3 at = original.position();
            copy.setPos(at.x + 1.0, at.y, at.z);
            helper.getLevel().addFreshEntity(copy);

            helper.runAfterDelay(5, () -> {
                helper.assertTrue(original.isAlive(), "Original should stay");
                helper.assertTrue(copy.isRemoved(), "Duplicate copy should be removed");
                helper.succeed();
            });
        });
    }

    @GameTest
    public void staleGenerationIsRemoved(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity original = ownedCompanion(helper, owner);

        helper.runAfterDelay(5, () -> {
            CompoundTag tag = save(helper, original);
            tag.putInt("Generation", 0); // cũ hơn bản ghi (generation 1)
            original.discard();

            SoulfellowEntity stale = loadCopy(helper, tag);
            stale.setUUID(UUID.randomUUID());
            Vec3 at = original.position();
            stale.setPos(at.x, at.y, at.z);
            helper.getLevel().addFreshEntity(stale);

            helper.runAfterDelay(5, () -> {
                helper.assertTrue(stale.isRemoved(), "Stale copy (generation 0) should be removed");
                helper.succeed();
            });
        });
    }

    // ---------- Quyền điều khiển ----------

    @GameTest
    public void strangerCannotControl(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        Player stranger = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        Vec3 at = companion.position();
        stranger.setPos(at.x - 1.0, at.y, at.z);

        Command before = companion.getCommand();
        stranger.setShiftKeyDown(true);
        companion.interact(stranger, InteractionHand.MAIN_HAND, companion.position());
        helper.assertValueEqual(companion.getCommand(), before, "command after stranger shift-click");

        SoulfellowMenu menu = new SoulfellowMenu(1, stranger.getInventory(), companion);
        helper.assertFalse(menu.stillValid(stranger), "Stranger must not keep the bag open");
        helper.succeed();
    }

    @GameTest
    public void bagClosesWhenOwnerTooFar(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);

        SoulfellowMenu menu = new SoulfellowMenu(1, owner.getInventory(), companion);
        helper.assertTrue(menu.stillValid(owner), "Owner next to companion should keep the bag open");

        // Bị đẩy ra xa 10 block (nổ, nước, mob...) thì túi phải đóng.
        Vec3 at = companion.position();
        owner.setPos(at.x + 10.0, at.y, at.z);
        helper.assertFalse(menu.stillValid(owner), "Bag must close when owner is 10 blocks away");
        helper.succeed();
    }

    // ---------- Giới hạn số Companion ----------

    @GameTest
    public void ownerCountIncludesCompanion(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        helper.succeedWhen(() -> helper.assertValueEqual(
                registry(helper).countActiveCompanions(owner.getUUID()), 1, "active companions of owner"));
    }

    // ---------- A1c: mob thù địch nhắm Companion ----------

    @GameTest(maxTicks = 100)
    public void zombieTargetsCompanion(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, 3, 1, 3);
        helper.succeedWhen(() -> helper.assertTrue(zombie.getTarget() == companion,
                "Zombie should target the companion"));
    }

    @GameTest(maxTicks = 100)
    public void neutralMobIgnoresCompanion(GameTestHelper helper) {
        floor(helper);
        helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        ZombifiedPiglin piglin = helper.spawn(EntityTypes.ZOMBIFIED_PIGLIN, 3, 1, 3);
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(piglin.getTarget() == null, "Neutral mob must not target an unprovoking companion");
            helper.succeed();
        });
    }

    // ---------- A1b: cách đánh theo tính cách ----------

    @GameTest
    public void combatStyleFollowsTraits(GameTestHelper helper) {
        TraitView sharp = TraitView.of(Trait.SHARP_EYED, Trait.BRAVE);
        TraitView clumsy = TraitView.of(Trait.CLUMSY, Trait.LAZY);
        helper.assertTrue(CombatStyle.reactionTicks(sharp) < CombatStyle.reactionTicks(clumsy),
                "Sharp-eyed should react faster than clumsy");
        helper.assertTrue(CombatStyle.critJumpChance(sharp) > CombatStyle.critJumpChance(clumsy),
                "Brave should crit-jump more often than clumsy");
        helper.assertTrue(CombatStyle.reactionTicks(TraitView.of()) >= 2, "Reaction never below 2 ticks");
        helper.assertValueEqual(CombatStyle.strafeBackward(TraitView.of(Trait.BRAVE)), 0.0F, "brave strafe backward");
        helper.assertTrue(CombatStyle.huntRange(TraitView.of(Trait.SHARP_EYED)) > CombatStyle.huntRange(TraitView.of(Trait.BRAVE)),
                "Sharp-eyed should spot monsters farther than brave");
        helper.assertTrue(CombatStyle.chaseLeash(TraitView.of(Trait.BRAVE)) > CombatStyle.chaseLeash(TraitView.of(Trait.SHARP_EYED)),
                "Brave should chase farther");
        helper.assertTrue(CombatStyle.unseenMemoryTicks(TraitView.of(Trait.BRAVE)) > CombatStyle.unseenMemoryTicks(TraitView.of()),
                "Brave should chase longer");
        helper.assertFalse(CombatStyle.blocksMeleeAtHealth(TraitView.of(Trait.BRAVE), 1.0F),
                "Brave at full health should not block melee");
        helper.assertTrue(CombatStyle.blocksMeleeAtHealth(TraitView.of(Trait.BRAVE), 0.4F),
                "Brave at low health should block melee");
        helper.assertTrue(CombatStyle.turtlesAtHealth(TraitView.of(Trait.COWARDLY), 0.4F),
                "Cowardly below half health should turtle");
        helper.assertFalse(CombatStyle.turtlesAtHealth(TraitView.of(), 0.4F),
                "Normal at 40% health should not turtle yet");
        helper.succeed();
    }

    // ---------- A1e: độ bền như người chơi ----------

    @GameTest
    public void weaponAndArmorWearDown(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 1, 1, 0);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));

        companion.doHurtTarget(helper.getLevel(), zombie);
        helper.assertValueEqual(companion.getMainHandItem().getDamageValue(), 1, "sword damage after one hit");

        companion.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(zombie), 4.0F);
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() >= 1,
                "Chestplate should lose durability when hit");
        helper.succeed();
    }

    // ---------- A1f: khiên ----------

    // Companion quay mặt về +z, zombie đứng trước mặt ở +z.
    private static SoulfellowEntity shieldBearer(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 0);
        companion.setYRot(0.0F);
        companion.setYHeadRot(0.0F);
        companion.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        companion.startUsingItem(InteractionHand.OFF_HAND);
        return companion;
    }

    @GameTest(maxTicks = 40)
    public void shieldBlocksFrontHit(GameTestHelper helper) {
        SoulfellowEntity companion = shieldBearer(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 1, 1, 2);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(companion.isBlocking(), "Companion should be blocking after the raise delay");
            float before = companion.getHealth();
            companion.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(zombie), 4.0F);
            helper.assertValueEqual(companion.getHealth(), before, "health after blocked hit");
            helper.assertTrue(companion.getOffhandItem().getDamageValue() > 0, "Shield should lose durability when blocking");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 40)
    public void axeDisablesShield(GameTestHelper helper) {
        SoulfellowEntity companion = shieldBearer(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 1, 1, 2);
        zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_AXE));
        helper.runAfterDelay(8, () -> {
            companion.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(zombie), 4.0F);
            helper.assertTrue(companion.getShieldControl().isDisabled(), "Axe hit should disable the shield");
            helper.assertFalse(companion.isBlocking(), "Shield should be lowered after an axe hit");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 20)
    public void raisingShieldSlowsDown(GameTestHelper helper) {
        SoulfellowEntity companion = shieldBearer(helper);
        double base = companion.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(companion.getAttributeValue(Attributes.MOVEMENT_SPEED) < base * 0.5,
                    "Using a shield should slow the companion like a player");
            companion.stopUsingItem();
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(companion.getAttributeValue(Attributes.MOVEMENT_SPEED) >= base * 0.99,
                        "Speed should return after lowering the shield");
                helper.succeed();
            });
        });
    }

    // ---------- A2: cung ----------

    private static SoulfellowEntity archer(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        companion.getBag().setItem(3, new ItemStack(Items.ARROW, 5));
        return companion;
    }

    @GameTest
    public void bowUsesArrowsAndDurability(GameTestHelper helper) {
        SoulfellowEntity companion = archer(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 3, 1, 3);
        helper.assertTrue(RangedCombat.shootBow(companion, zombie, 1.0F), "Should shoot with arrows in the bag");
        helper.assertValueEqual(companion.getBag().getItem(3).getCount(), 4, "arrows left");
        helper.assertValueEqual(companion.getMainHandItem().getDamageValue(), 1, "bow damage after one shot");
        helper.succeed();
    }

    @GameTest
    public void infinityBowKeepsArrows(GameTestHelper helper) {
        SoulfellowEntity companion = archer(helper);
        companion.getMainHandItem().enchant(helper.getLevel().registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.INFINITY), 1);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 3, 1, 3);
        RangedCombat.shootBow(companion, zombie, 1.0F);
        helper.assertValueEqual(companion.getBag().getItem(3).getCount(), 5, "arrows left with Infinity");
        helper.succeed();
    }

    @GameTest
    public void noShootingThroughFriends(GameTestHelper helper) {
        SoulfellowEntity companion = archer(helper);
        helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 2); // đứng chắn giữa
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 0, 1, 3);
        helper.assertFalse(RangedCombat.isLineOfFireClear(companion, zombie),
                "Another companion stands in the line of fire");
        helper.succeed();
    }

    @GameTest
    public void switchesBetweenBowAndSword(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        companion.getBag().setItem(0, new ItemStack(Items.BOW));
        companion.getBag().setItem(1, new ItemStack(Items.ARROW, 16));

        companion.getWeaponSwitcher().chooseWeapon(10.0);
        helper.assertTrue(companion.getMainHandItem().is(Items.BOW), "Far target: should hold the bow");
        helper.assertTrue(companion.getBag().getItem(0).is(Items.IRON_SWORD), "Sword goes into the bow's bag slot");

        companion.getWeaponSwitcher().chooseWeapon(2.0);
        helper.assertTrue(companion.getMainHandItem().is(Items.IRON_SWORD), "Close target: should hold the sword");
        helper.succeed();
    }

    // ---------- A2: nỏ ----------

    @GameTest(maxTicks = 80)
    public void crossbowLoadsAndShoots(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        companion.getBag().setItem(2, new ItemStack(Items.ARROW, 5));
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 3, 1, 3);
        companion.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(CrossbowItem.isCharged(companion.getMainHandItem()), "Crossbow should be loaded after 1.25s");
            helper.assertValueEqual(companion.getBag().getItem(2).getCount(), 4, "arrows left after loading");
            companion.releaseUsingItem();
            helper.assertTrue(RangedCombat.shootCrossbow(companion, zombie), "Loaded crossbow should fire");
            helper.assertFalse(CrossbowItem.isCharged(companion.getMainHandItem()), "Crossbow is empty after firing");
            helper.assertValueEqual(companion.getMainHandItem().getDamageValue(), 1, "crossbow damage after one shot");
            helper.succeed();
        });
    }

    // ---------- A2c: đinh ba ----------

    @GameTest(maxTicks = 20)
    public void loyaltyTridentComesBack(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        ItemStack trident = new ItemStack(Items.TRIDENT);
        trident.enchant(helper.getLevel().registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOYALTY), 3);
        companion.setItemSlot(EquipmentSlot.MAINHAND, trident);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 3, 1, 3);

        helper.assertTrue(RangedCombat.throwTrident(companion, zombie), "Loyalty trident should be thrown");
        helper.assertTrue(companion.getMainHandItem().isEmpty(), "Hand is empty while the trident flies");
        helper.assertTrue(companion.hasThrownTrident(), "Companion remembers the thrown trident");

        companion.getThrownTridentEntity().discard(); // giả lập đinh ba bay về tới nơi
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(companion.getMainHandItem().is(Items.TRIDENT), "Trident should be back in hand");
            helper.assertValueEqual(companion.getMainHandItem().getDamageValue(), 1, "trident damage after one throw");
            helper.succeed();
        });
    }

    @GameTest
    public void plainTridentIsNotThrown(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 3, 1, 3);
        helper.assertFalse(RangedCombat.throwTrident(companion, zombie), "Trident without Loyalty must not be thrown");
        helper.assertTrue(companion.getMainHandItem().is(Items.TRIDENT), "Trident stays in hand");
        helper.succeed();
    }

    // ---------- Quái khối (slime, magma cube) ----------

    @GameTest
    public void slimeHurtsCompanionOnTouch(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        Slime slime = helper.spawn(EntityTypes.SLIME, 1, 1, 2);
        slime.setSize(2, true);
        float before = companion.getHealth();
        slime.push(companion);
        helper.assertTrue(companion.getHealth() < before, "A size-2 slime touching the companion should hurt it");
        helper.succeed();
    }

    // ---------- A3d: hạ Creeper ----------

    @GameTest
    public void creeperWeaponChoice(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        Creeper creeper = helper.spawnWithNoFreeWill(EntityTypes.CREEPER, 3, 1, 3);
        companion.setTarget(creeper);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        companion.getBag().setItem(0, new ItemStack(Items.BOW));
        companion.getBag().setItem(1, new ItemStack(Items.ARROW, 16));

        // Creeper đầy máu: kiếm sắt không chém chết một nhát, đứng gần vẫn đổi sang cung.
        helper.assertFalse(CreeperTactics.canOneShot(companion, creeper), "Iron sword cannot one-shot a full creeper");
        companion.getWeaponSwitcher().chooseWeapon(2.0);
        helper.assertTrue(companion.getMainHandItem().is(Items.BOW), "Creeper: prefer the bow even when close");

        // Creeper còn ít máu: lấy kiếm ra chém một nhát, kể cả khi đứng xa.
        creeper.setHealth(5.0F);
        companion.getWeaponSwitcher().chooseWeapon(10.0);
        helper.assertTrue(companion.getMainHandItem().is(Items.IRON_SWORD), "Low creeper: take the sword for a one-shot");
        helper.assertTrue(CreeperTactics.canOneShot(companion, creeper), "Iron sword one-shots a 5 HP creeper");
        helper.succeed();
    }

    // ---------- A3g: chém quét như người chơi ----------

    @GameTest
    public void companionHasSweepingAttribute(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        helper.assertTrue(companion.getAttribute(Attributes.SWEEPING_DAMAGE_RATIO) != null,
                "Companion needs SWEEPING_DAMAGE_RATIO like a player (Sweeping Edge)");
        helper.succeed();
    }

    // ---------- A5a: thanh đói như người chơi ----------

    @GameTest
    public void hungerWorksLikePlayer(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        CompanionHunger hunger = companion.getHunger();
        helper.assertValueEqual(hunger.getFoodLevel(), 20, "starting food");

        // Kiệt sức quá 4: trừ bão hòa trước (5 -> 4), độ no giữ nguyên.
        hunger.addExhaustion(4.5F);
        hunger.tick(companion, helper.getLevel());
        helper.assertValueEqual(hunger.getSaturationLevel(), 4.0F, "saturation after exhaustion");
        helper.assertValueEqual(hunger.getFoodLevel(), 20, "food after exhaustion");

        // Đói từ 6 trở xuống thì không chạy nhanh được.
        hunger.setFoodLevel(6);
        helper.assertFalse(hunger.hasEnoughFood(), "Food 6 should be too hungry to sprint");
        hunger.setFoodLevel(7);
        helper.assertTrue(hunger.hasEnoughFood(), "Food 7 can sprint");

        // Lưu / đọc giữ nguyên thanh đói.
        hunger.setFoodLevel(11);
        SoulfellowEntity copy = loadCopy(helper, save(helper, companion));
        helper.assertValueEqual(copy.getHunger().getFoodLevel(), 11, "food after save/load");
        helper.succeed();
    }

    // ---------- A5b: tự ăn ----------

    @GameTest(maxTicks = 60)
    public void companionEatsSafeFood(GameTestHelper helper) {
        helper.assertTrue(CompanionEatGoal.isEverydayFood(new ItemStack(Items.BREAD)), "Bread is everyday food");
        helper.assertTrue(CompanionEatGoal.isEverydayFood(new ItemStack(Items.SUSPICIOUS_STEW)), "Suspicious stew is allowed");
        helper.assertFalse(CompanionEatGoal.isEverydayFood(new ItemStack(Items.ROTTEN_FLESH)), "Never eat rotten flesh");
        helper.assertFalse(CompanionEatGoal.isEverydayFood(new ItemStack(Items.SPIDER_EYE)), "Never eat spider eye");
        helper.assertFalse(CompanionEatGoal.isEverydayFood(new ItemStack(Items.PUFFERFISH)), "Never eat pufferfish");
        helper.assertFalse(CompanionEatGoal.isEverydayFood(new ItemStack(Items.POISONOUS_POTATO)), "Never eat poisonous potato");
        helper.assertFalse(CompanionEatGoal.isEverydayFood(new ItemStack(Items.CHICKEN)), "Never eat raw chicken");
        helper.assertFalse(CompanionEatGoal.isEverydayFood(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE)), "Enchanted golden apple is saved for revival");

        // Ăn xong thì cộng độ no như người chơi (Bánh mì +5).
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.getHunger().setFoodLevel(10);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD, 2));
        companion.startUsingItem(InteractionHand.MAIN_HAND);
        helper.runAfterDelay(40, () -> {
            helper.assertValueEqual(companion.getHunger().getFoodLevel(), 15, "food after eating bread");
            helper.assertValueEqual(companion.getMainHandItem().getCount(), 1, "one bread eaten");
            helper.succeed();
        });
    }

    // ---------- A5b3: rút lui hồi sức ----------

    @GameTest
    public void retreatThresholdsByTrait(GameTestHelper helper) {
        helper.assertValueEqual(CombatStyle.retreatHealth(TraitView.of(Trait.BRAVE)), 0.3F, "brave retreat");
        helper.assertValueEqual(CombatStyle.retreatHealth(TraitView.of()), 0.4F, "normal retreat");
        helper.assertValueEqual(CombatStyle.retreatHealth(TraitView.of(Trait.COWARDLY)), 0.55F, "cowardly retreat");
        helper.succeed();
    }

    // ---------- A5c: nhặt đồ cần thiết, tự mặc giáp ----------

    @GameTest
    public void picksUpOnlyUsefulItems(GameTestHelper helper) {
        helper.assertTrue(CompanionPickup.wantsToPickUp(new ItemStack(Items.BREAD)), "Food is useful");
        helper.assertTrue(CompanionPickup.wantsToPickUp(new ItemStack(Items.IRON_SWORD)), "Weapons are useful");
        helper.assertTrue(CompanionPickup.wantsToPickUp(new ItemStack(Items.IRON_PICKAXE)), "Tools are useful");
        helper.assertTrue(CompanionPickup.wantsToPickUp(new ItemStack(Items.COBBLESTONE)), "Filler blocks are useful");
        helper.assertTrue(CompanionPickup.wantsToPickUp(new ItemStack(Items.IRON_HELMET)), "Armor is useful");
        helper.assertTrue(CompanionPickup.wantsToPickUp(new ItemStack(Items.ARROW)), "Arrows are useful");
        helper.assertTrue(CompanionPickup.wantsToPickUp(new ItemStack(Items.ROTTEN_FLESH)), "Rotten flesh is mob loot");
        helper.assertFalse(CompanionPickup.wantsToPickUp(new ItemStack(Items.POPPY)), "Flowers are left for the owner");
        helper.assertFalse(CompanionPickup.wantsToPickUp(new ItemStack(Items.CARVED_PUMPKIN)), "Carved pumpkin is not armor");
        helper.succeed();
    }

    @GameTest
    public void autoEquipsBetterArmor(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        companion.getBag().setItem(0, new ItemStack(Items.IRON_HELMET));
        companion.getBag().setItem(1, new ItemStack(Items.SHIELD));
        companion.autoEquip();
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "Should wear the iron helmet");
        helper.assertTrue(companion.getBag().getItem(0).is(Items.LEATHER_HELMET), "Old helmet goes back to the bag");
        helper.assertTrue(companion.getOffhandItem().is(Items.SHIELD), "Empty off hand takes the shield");
        helper.succeed();
    }

    // ---------- A4: gục ngã ----------

    @GameTest
    public void ownedCompanionGetsDownedInsteadOfDying(GameTestHelper helper) {
        floor(helper);
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.bindTo(owner);
        companion.hurtServer(helper.getLevel(), companion.damageSources().generic(), 100.0F);
        helper.assertTrue(companion.isAlive(), "Owned companion should survive the killing blow");
        helper.assertTrue(companion.isDowned(), "Owned companion should be downed");

        // Đang gục: bị đánh không mất máu.
        companion.hurtServer(helper.getLevel(), companion.damageSources().generic(), 100.0F);
        helper.assertTrue(companion.isAlive() && companion.isDowned(), "Hits while downed only cost time");

        // Hồi máu không phải do chủ ném thuốc thì không dậy.
        companion.heal(4.0F);
        helper.assertTrue(companion.isDowned(), "Healing not from the owner's thrown potion does not revive");

        // /kill vẫn chết thật.
        companion.kill(helper.getLevel());
        helper.assertFalse(companion.isAlive(), "Kill command bypasses being downed");
        helper.succeed();
    }

    @GameTest
    public void unownedCompanionDiesNormally(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 0);
        companion.hurtServer(helper.getLevel(), companion.damageSources().generic(), 100.0F);
        helper.assertFalse(companion.isAlive(), "Companion without owner just dies");
        helper.succeed();
    }

    // ---------- A4b: linh hồn về vòng tay ----------

    @GameTest
    public void soulReturnsToBraceletWhenTimeRunsOut(GameTestHelper helper) {
        floor(helper);
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        companion.bindTo(owner);
        registry(helper).onEntityLoaded(companion);
        companion.getBag().setItem(0, new ItemStack(Items.BREAD, 3));
        companion.hurtServer(helper.getLevel(), companion.damageSources().generic(), 100.0F);
        helper.assertTrue(companion.isDowned(), "Companion should be downed first");

        companion.returnSoulToBracelet();
        helper.assertTrue(companion.isRemoved(), "Body disappears when the soul returns");
        CompanionRecord record = registry(helper).getRecord(companion.getCompanionId());
        helper.assertTrue(record != null && record.state() == RecordState.SOUL, "Record should be SOUL");
        helper.assertTrue(record.soul() != null, "Soul data should be stored");
        helper.assertFalse(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                companion.getBoundingBox().inflate(3.0)).isEmpty(), "Items should drop where the companion fell");
        helper.succeed();
    }

    // ---------- A4c1: Bàn tế, Bệ hiến tế ----------

    @GameTest
    public void pedestalHoldsOneItem(GameTestHelper helper) {
        helper.setBlock(1, 1, 1, ModBlocks.SOUL_PEDESTAL);
        helper.assertBlockPresent(ModBlocks.SOUL_PEDESTAL, 1, 1, 1);
        helper.setBlock(2, 1, 1, ModBlocks.SOUL_ALTAR);
        helper.assertBlockPresent(ModBlocks.SOUL_ALTAR, 2, 1, 1);
        SoulPedestalBlockEntity pedestal = (SoulPedestalBlockEntity) helper.getLevel()
                .getBlockEntity(helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1)));
        pedestal.setItem(new ItemStack(Items.DIAMOND));
        helper.assertTrue(pedestal.getItem().is(Items.DIAMOND), "Pedestal should hold the diamond");
        helper.assertTrue(pedestal.takeItem().is(Items.DIAMOND) && pedestal.isEmpty(), "Taking returns the item and empties the pedestal");
        helper.succeed();
    }

    // ---------- A4c2: nghi lễ hồi sinh ----------

    private static final BlockPos ALTAR = new BlockPos(2, 1, 2);

    // Companion có chủ, gục rồi linh hồn về vòng. Trả về companionId.
    private static UUID soulCompanion(GameTestHelper helper) {
        return soulCompanion(helper, helper.makeMockPlayer(GameType.SURVIVAL));
    }

    private static UUID soulCompanion(GameTestHelper helper, Player owner) {
        helper.setBlock(6, 0, 6, Blocks.STONE);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 6, 1, 6);
        companion.bindTo(owner);
        registry(helper).onEntityLoaded(companion);
        companion.hurtServer(helper.getLevel(), companion.damageSources().generic(), 100.0F);
        companion.returnSoulToBracelet();
        return companion.getCompanionId();
    }

    private static ItemStack bracelet(UUID companionId, int tier) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Soulfellow.id("bond_bracelet")));
        stack.set(ModComponents.BOND_COMPANION, companionId);
        stack.set(ModComponents.BOND_TIER, tier);
        return stack;
    }

    private static SoulPedestalBlockEntity pedestal(GameTestHelper helper, SoulRitual.Role role) {
        return (SoulPedestalBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(role.pedestalPos(ALTAR)));
    }

    // Bàn tế ở giữa, 4 bệ cách 2 khối. Đồ đặt theo thứ tự Thánh tích, Sinh mệnh, Dẫn hồn, Căn cơ.
    private static void buildAltar(GameTestHelper helper, ItemStack bracelet, ItemStack... offerings) {
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        for (SoulRitual.Role role : SoulRitual.Role.values()) {
            helper.setBlock(role.pedestalPos(ALTAR), ModBlocks.SOUL_PEDESTAL);
            pedestal(helper, role).setItem(offerings[role.ordinal()]);
        }
        helper.setBlock(ALTAR, ModBlocks.SOUL_ALTAR);
        SoulAltarBlockEntity altar = (SoulAltarBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(ALTAR));
        altar.setItem(bracelet);
    }

    @GameTest(maxTicks = 220)
    public void tierOneRitualPutsSoulToRest(GameTestHelper helper) {
        UUID id = soulCompanion(helper);
        buildAltar(helper, bracelet(id, 1),
                new ItemStack(Items.SOUL_TORCH), new ItemStack(Items.APPLE),
                new ItemStack(Items.CANDLE), new ItemStack(Items.OAK_LOG));
        helper.succeedWhen(() -> {
            CompanionRecord record = registry(helper).getRecord(id);
            helper.assertTrue(record != null && record.state() == RecordState.RESTING, "Soul should be resting after the ritual");
            for (SoulRitual.Role role : SoulRitual.Role.values()) {
                helper.assertTrue(pedestal(helper, role).isEmpty(), "Offering on " + role.name() + " should be consumed");
            }
        });
    }

    @GameTest(maxTicks = 220)
    public void offeringOnWrongPedestalDoesNothing(GameTestHelper helper) {
        UUID id = soulCompanion(helper);
        // Táo và Đuốc linh hồn bị đặt đổi chỗ.
        buildAltar(helper, bracelet(id, 1),
                new ItemStack(Items.APPLE), new ItemStack(Items.SOUL_TORCH),
                new ItemStack(Items.CANDLE), new ItemStack(Items.OAK_LOG));
        helper.runAfterDelay(200, () -> {
            CompanionRecord record = registry(helper).getRecord(id);
            helper.assertTrue(record != null && record.state() == RecordState.SOUL, "Soul should stay in the bracelet");
            helper.assertTrue(pedestal(helper, SoulRitual.Role.THANH_TICH).getItem().is(Items.APPLE), "Nothing is consumed");
            helper.succeed();
        });
    }

    // ---------- Bước 2: bệ thức tỉnh ----------

    @GameTest(maxTicks = 60)
    public void correctOfferingAwakensPedestal(GameTestHelper helper) {
        UUID id = soulCompanion(helper);
        // Bệ Căn cơ đặt sai đồ (Đất) nên nghi lễ không chạy, chỉ 3 bệ đúng thức tỉnh.
        buildAltar(helper, bracelet(id, 1),
                new ItemStack(Items.SOUL_TORCH), new ItemStack(Items.APPLE),
                new ItemStack(Items.CANDLE), new ItemStack(Items.DIRT));
        helper.runAfterDelay(30, () -> {
            SoulAltarBlockEntity altar = (SoulAltarBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(ALTAR));
            helper.assertTrue(altar.getSoulTier() == 1, "Altar should report the soul's tier");
            helper.assertTrue(helper.getBlockState(SoulRitual.Role.THANH_TICH.pedestalPos(ALTAR)).getValue(SoulPedestalBlock.LIT),
                    "Pedestal with the right offering should awaken");
            helper.assertFalse(helper.getBlockState(SoulRitual.Role.CAN_CO.pedestalPos(ALTAR)).getValue(SoulPedestalBlock.LIT),
                    "Pedestal with the wrong offering stays dark");
            helper.assertTrue(pedestal(helper, SoulRitual.Role.THANH_TICH).getItem().is(Items.SOUL_TORCH),
                    "Awakening keeps the offering on the pedestal");
            helper.succeed();
        });
    }

    // ---------- A4c3: linh hồn nghỉ, gọi về ----------

    @GameTest
    public void restingBraceletShowsBarThenGlows(GameTestHelper helper) {
        UUID id = soulCompanion(helper);
        long now = helper.getLevel().getGameTime();
        registry(helper).beginRest(id, now + 2400L);
        CompanionRecord record = registry(helper).getRecord(id);
        ItemStack stack = bracelet(id, 3);
        BondBraceletItem.refreshRestAppearance(stack, record, now);
        helper.assertTrue(stack.getItem().isBarVisible(stack), "Resting bracelet shows the rest bar");
        helper.assertTrue(stack.getOrDefault(ModComponents.REST_LEFT, 0) == 120, "120 seconds of rest left");
        BondBraceletItem.refreshRestAppearance(stack, record, now + 1200L);
        helper.assertTrue(stack.getItem().getBarWidth(stack) > 0, "Bar fills while resting");
        BondBraceletItem.refreshRestAppearance(stack, record, now + 2400L);
        helper.assertFalse(stack.getItem().isBarVisible(stack), "Bar disappears when rest is over");
        helper.assertTrue(Boolean.TRUE.equals(stack.get(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE)),
                "Ready bracelet glows");
        helper.succeed();
    }

    @GameTest
    public void readySoulComesBackFresh(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        UUID id = soulCompanion(helper, owner);
        registry(helper).beginRest(id, helper.getLevel().getGameTime());
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        owner.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
        ItemStack stack = bracelet(id, 1);
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.getItem().use(helper.getLevel(), owner, InteractionHand.MAIN_HAND);

        CompanionRecord record = registry(helper).getRecord(id);
        helper.assertTrue(record != null && record.state() == RecordState.LOADED, "Record is back to LOADED");
        helper.assertTrue(record.soul() == null, "Soul data is cleared after revival");
        SoulfellowEntity companion = registry(helper).findLoaded(helper.getLevel().getServer(), id);
        helper.assertTrue(companion != null, "Companion is back in the world");
        helper.assertFalse(companion.isDowned(), "Revived companion is not downed");
        helper.assertTrue(companion.getHealth() == companion.getMaxHealth(), "Full health");
        helper.assertTrue(companion.getHunger().getFoodLevel() == 20, "Full food");
        helper.assertTrue(companion.getGeneration() == 2, "Generation goes up by one");
        helper.assertTrue(companion.getMainHandItem().isEmpty() && companion.getBag().isEmpty(), "Comes back empty-handed");
        helper.succeed();
    }

    // ---------- A6a: hiểu biết vật phẩm ----------

    private static void assertRole(GameTestHelper helper, net.minecraft.world.item.Item item, ItemKnowledge.Role expected) {
        ItemKnowledge.Role actual = ItemKnowledge.role(new ItemStack(item));
        helper.assertTrue(actual == expected, item + " should be " + expected + " but was " + actual);
    }

    @GameTest
    public void itemKnowledgeKnowsEveryRole(GameTestHelper helper) {
        assertRole(helper, Items.ENCHANTED_GOLDEN_APPLE, ItemKnowledge.Role.REVIVAL_ITEM);
        assertRole(helper, Items.GOLDEN_APPLE, ItemKnowledge.Role.EMERGENCY_FOOD);
        assertRole(helper, Items.CHORUS_FRUIT, ItemKnowledge.Role.EMERGENCY_FOOD);
        assertRole(helper, Items.ROTTEN_FLESH, ItemKnowledge.Role.HARMFUL_FOOD);
        assertRole(helper, Items.BREAD, ItemKnowledge.Role.FOOD);
        assertRole(helper, Items.TNT, ItemKnowledge.Role.DANGEROUS);
        assertRole(helper, Items.LAVA_BUCKET, ItemKnowledge.Role.DANGEROUS);
        assertRole(helper, Items.ELYTRA, ItemKnowledge.Role.RESERVED);
        assertRole(helper, Items.ENDER_PEARL, ItemKnowledge.Role.RESERVED);
        assertRole(helper, Items.TOTEM_OF_UNDYING, ItemKnowledge.Role.RESERVED);
        assertRole(helper, Items.DIAMOND_SWORD, ItemKnowledge.Role.WEAPON);
        assertRole(helper, Items.SHIELD, ItemKnowledge.Role.WEAPON);
        assertRole(helper, Items.IRON_CHESTPLATE, ItemKnowledge.Role.ARMOR);
        assertRole(helper, Items.IRON_PICKAXE, ItemKnowledge.Role.TOOL);
        assertRole(helper, Items.COBBLESTONE, ItemKnowledge.Role.FILLER_BLOCK);
        assertRole(helper, Items.OAK_PLANKS, ItemKnowledge.Role.FILLER_BLOCK);
        assertRole(helper, Items.POPPY, ItemKnowledge.Role.OTHER);
        assertRole(helper, Items.CARVED_PUMPKIN, ItemKnowledge.Role.OTHER);
        helper.assertTrue(ItemKnowledge.isForbiddenToUse(new ItemStack(Items.TNT)), "TNT is never used");
        helper.assertFalse(CompanionPickup.wantsToPickUp(new ItemStack(Items.ELYTRA)), "Elytra is left for the owner");
        helper.assertFalse(CompanionPickup.wantsToPickUp(new ItemStack(Items.ENDER_PEARL)), "Ender pearls are left for the owner");
        helper.assertTrue(ItemKnowledge.describeKey(new ItemStack(Items.TNT)).equals("soulfellow.knowledge.dangerous"), "TNT refusal explains why");
        helper.succeed();
    }

    @GameTest
    public void companionNeverWearsElytraByItself(GameTestHelper helper) {
        helper.setBlock(1, 0, 1, Blocks.STONE);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        companion.getBag().setItem(0, new ItemStack(Items.ELYTRA));
        companion.autoEquip();
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "Elytra is not worn");
        helper.assertTrue(companion.getBag().getItem(0).is(Items.ELYTRA), "Elytra stays in the bag");
        companion.getBag().setItem(1, new ItemStack(Items.IRON_CHESTPLATE));
        companion.autoEquip();
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "Real armor is still worn");
        helper.succeed();
    }

    // ---------- A6b: tránh bẫy ----------

    private static net.minecraft.world.level.pathfinder.PathType trapAt(GameTestHelper helper, int x, int y, int z) {
        return TrapAwareness.trapPathType(helper.getLevel(), helper.absolutePos(new BlockPos(x, y, z)));
    }

    @GameTest
    public void trapAwarenessKnowsTraps(GameTestHelper helper) {
        for (int x = 0; x <= 7; x++) {
            for (int z = 0; z <= 7; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        helper.setBlock(1, 1, 1, Blocks.TRIPWIRE);
        helper.setBlock(3, 1, 1, Blocks.STONE_PRESSURE_PLATE);
        helper.setBlock(6, 1, 1, Blocks.OAK_PRESSURE_PLATE);
        helper.setBlock(6, 1, 2, Blocks.OAK_DOOR);
        helper.setBlock(1, 1, 6, Blocks.DISPENSER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DispenserBlock.FACING, net.minecraft.core.Direction.EAST));
        helper.assertTrue(trapAt(helper, 1, 1, 1) == net.minecraft.world.level.pathfinder.PathType.BLOCKED, "Never step on tripwire");
        helper.assertTrue(trapAt(helper, 3, 1, 1) == net.minecraft.world.level.pathfinder.PathType.BLOCKED, "Lone pressure plate is a trap");
        helper.assertTrue(trapAt(helper, 6, 1, 1) == null, "Pressure plate next to a door opens the door");
        helper.assertTrue(trapAt(helper, 3, 1, 6) == net.minecraft.world.level.pathfinder.PathType.DAMAGE_CAUTIOUS, "In front of a dispenser");
        helper.assertTrue(trapAt(helper, 1, 1, 4) == null, "Beside the dispenser is safe");
        helper.succeed();
    }

    @GameTest
    public void companionPathGoesAroundTripwire(GameTestHelper helper) {
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        helper.setBlock(2, 1, 3, Blocks.TRIPWIRE);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 2, 1, 1);
        BlockPos trap = helper.absolutePos(new BlockPos(2, 1, 3));
        // Chờ Companion chạm đất: tìm đường chỉ chạy khi đang đứng trên nền.
        helper.runAfterDelay(20, () -> {
            net.minecraft.world.level.pathfinder.Path path = companion.getNavigation().createPath(helper.absolutePos(new BlockPos(2, 1, 5)), 0);
            helper.assertTrue(path != null && path.canReach(), "A path around the tripwire exists");
            for (int i = 0; i < path.getNodeCount(); i++) {
                net.minecraft.world.level.pathfinder.Node node = path.getNode(i);
                helper.assertFalse(node.x == trap.getX() && node.y == trap.getY() && node.z == trap.getZ(), "Path never steps on the tripwire");
            }
            helper.succeed();
        });
    }

    // ---------- A6c: quái đặc biệt ----------

    @GameTest
    public void specialMobsAreLeftAloneUnlessProvoked(GameTestHelper helper) {
        for (int x = 0; x <= 7; x++) {
            for (int z = 0; z <= 7; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        companion.bindTo(owner);
        Mob warden = helper.spawnWithNoFreeWill(EntityTypes.WARDEN, 6, 1, 6);
        Mob enderman = helper.spawnWithNoFreeWill(EntityTypes.ENDERMAN, 3, 1, 1);
        Mob piglin = helper.spawnWithNoFreeWill(EntityTypes.PIGLIN, 1, 1, 4);
        Mob zombifiedPiglin = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIFIED_PIGLIN, 4, 1, 4);
        Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 2, 1, 6);

        helper.assertFalse(CompanionTargetRules.isValidTarget(companion, warden), "Never fight the Warden");
        helper.assertFalse(CompanionTargetRules.isValidTarget(companion, enderman), "Calm Enderman is left alone");
        helper.assertFalse(CompanionTargetRules.isValidTarget(companion, piglin), "Calm Piglin is left alone");
        helper.assertFalse(CompanionTargetRules.isValidTarget(companion, zombifiedPiglin), "Calm Zombified Piglin is left alone");
        helper.assertTrue(CompanionTargetRules.isValidTarget(companion, zombie), "Zombies are fair game");

        enderman.setTarget(companion);
        helper.assertTrue(CompanionTargetRules.isValidTarget(companion, enderman), "Fight back an angry Enderman");
        zombifiedPiglin.setTarget(owner);
        helper.assertFalse(CompanionTargetRules.isValidTarget(companion, zombifiedPiglin), "Do not join the owner's gold farm fight");
        zombifiedPiglin.setTarget(companion);
        helper.assertTrue(CompanionTargetRules.isValidTarget(companion, zombifiedPiglin), "Defend itself from a Zombified Piglin");
        helper.succeed();
    }

    @GameTest(maxTicks = 200)
    public void companionBacksAwayFromWarden(GameTestHelper helper) {
        for (int x = 0; x <= 7; x++) {
            for (int z = 0; z <= 7; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        helper.spawnWithNoFreeWill(EntityTypes.WARDEN, 1, 1, 1);
        SoulfellowEntity companion = helper.spawn(ModEntities.SOULFELLOW, 3, 1, 3);
        BlockPos wardenPos = helper.absolutePos(new BlockPos(1, 1, 1));
        double start = companion.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(wardenPos));
        helper.succeedWhen(() -> {
            double now = companion.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(wardenPos));
            helper.assertTrue(now > start + 2.5, "Companion moves away from the Warden");
        });
    }

    @GameTest
    public void companionWearsGoldInTheNether(GameTestHelper helper) {
        helper.setBlock(1, 0, 1, Blocks.STONE);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        companion.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        companion.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        companion.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        companion.getBag().setItem(0, new ItemStack(Items.GOLDEN_CHESTPLATE));

        companion.autoEquip(true);
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.GOLDEN_CHESTPLATE), "Wears gold in the Nether");
        helper.assertTrue(companion.getBag().getItem(0).is(Items.IRON_CHESTPLATE), "Iron chestplate goes to the bag");
        companion.autoEquip(true);
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.GOLDEN_CHESTPLATE), "Keeps the only gold piece on");

        companion.autoEquip(false);
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "Back to better armor outside the Nether");
        helper.succeed();
    }

    @GameTest
    public void goldTrimCountsInTheNether(GameTestHelper helper) {
        helper.setBlock(1, 0, 1, Blocks.STONE);
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        var registries = helper.getLevel().registryAccess();
        ItemStack trimmed = new ItemStack(Items.DIAMOND_CHESTPLATE);
        trimmed.set(net.minecraft.core.component.DataComponents.TRIM, new net.minecraft.world.item.equipment.trim.ArmorTrim(
                registries.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(net.minecraft.world.item.equipment.trim.TrimMaterials.GOLD),
                registries.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(net.minecraft.world.item.equipment.trim.TrimPatterns.COAST)));
        companion.setItemSlot(EquipmentSlot.CHEST, trimmed);
        companion.getBag().setItem(0, new ItemStack(Items.GOLDEN_HELMET));
        companion.autoEquip(true);
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), "Gold-trimmed diamond chestplate stays on");
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.GOLDEN_HELMET), "Empty head slot still takes the helmet");
        helper.succeed();
    }

    // ---------- A7a: bảng tính cách mới ----------

    @GameTest
    public void everyTraitHasExactlyOneOpposite(GameTestHelper helper) {
        helper.assertValueEqual(com.tranquoc.soulfellow.personality.Trait.values().length, 40, "40 traits");
        for (com.tranquoc.soulfellow.personality.Trait t : com.tranquoc.soulfellow.personality.Trait.values()) {
            long opposites = java.util.Arrays.stream(com.tranquoc.soulfellow.personality.Trait.values()).filter(t::conflictsWith).count();
            helper.assertValueEqual(opposites, 1L, t + " opposite count");
            helper.assertTrue(t.opposite().opposite() == t, t + " opposite is symmetric");
        }
        helper.succeed();
    }

    @GameTest
    public void rollerGivesTwoRootTraitsAndSeparateLuck(GameTestHelper helper) {
        net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(42L);
        for (int i = 0; i < 500; i++) {
            List<com.tranquoc.soulfellow.personality.Trait> rolled = com.tranquoc.soulfellow.personality.TraitRoller.roll(random);
            helper.assertValueEqual(rolled.size(), 2, "two root traits");
            helper.assertFalse(rolled.get(0).conflictsWith(rolled.get(1)), "root traits are never opposites");
        }
        int lucky = 0;
        int unlucky = 0;
        for (int i = 0; i < 4000; i++) {
            com.tranquoc.soulfellow.personality.CoreTrait core = com.tranquoc.soulfellow.personality.CoreTrait.roll(random);
            if (core == com.tranquoc.soulfellow.personality.CoreTrait.LUCKY) lucky++;
            if (core == com.tranquoc.soulfellow.personality.CoreTrait.UNLUCKY) unlucky++;
        }
        helper.assertTrue(lucky > 280 && lucky < 520, "about 10% lucky, got " + lucky);
        helper.assertTrue(unlucky > 460 && unlucky < 740, "about 15% unlucky, got " + unlucky);
        helper.succeed();
    }

    @GameTest
    public void traitLevelsAndCoreTraitSurviveSaveLoad(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity original = ownedCompanion(helper, owner);
        original.rollRandomIdentity();
        com.tranquoc.soulfellow.personality.Trait first = original.getTraits().get(0);
        original.setTraitLevel(first, com.tranquoc.soulfellow.personality.TraitLevel.MORE);

        SoulfellowEntity copy = loadCopy(helper, save(helper, original));
        helper.assertValueEqual(copy.getTraits(), original.getTraits(), "traits");
        helper.assertValueEqual(copy.getTraitLevel(first), com.tranquoc.soulfellow.personality.TraitLevel.MORE, "level of " + first);
        helper.assertValueEqual(copy.getCoreTrait(), original.getCoreTrait(), "core trait");
        helper.assertValueEqual(copy.traitStrength(first), 1.5F, "More is 1.5x");
        helper.succeed();
    }

    // ---------- A7b: tác dụng của tính cách theo mức ----------

    @GameTest
    public void traitLevelsScaleCombatStyle(GameTestHelper helper) {
        TraitView none = TraitView.of();
        float braveLess = CombatStyle.retreatHealth(TraitView.withLevel(Trait.BRAVE, TraitLevel.LESS));
        float braveMore = CombatStyle.retreatHealth(TraitView.withLevel(Trait.BRAVE, TraitLevel.MORE));
        helper.assertTrue(braveLess > 0.3F && braveLess < 0.4F, "Less brave retreats between brave and normal, got " + braveLess);
        helper.assertTrue(braveMore < 0.3F, "More brave retreats later than brave, got " + braveMore);
        helper.assertTrue(CombatStyle.retreatHealth(TraitView.withLevel(Trait.COWARDLY, TraitLevel.MORE)) > 0.55F,
                "More cowardly retreats earlier");
        helper.assertValueEqual(CombatStyle.strafeBackward(TraitView.withLevel(Trait.BRAVE, TraitLevel.MORE)), 0.0F,
                "strafe never goes forward");

        helper.assertTrue(CombatStyle.retreatHealth(TraitView.of(Trait.RECKLESS)) < CombatStyle.retreatHealth(none),
                "Reckless retreats later");
        helper.assertTrue(CombatStyle.retreatHealth(TraitView.of(Trait.CAUTIOUS)) > CombatStyle.retreatHealth(none),
                "Cautious retreats earlier");
        helper.assertTrue(CombatStyle.creeperSafetyMargin(TraitView.of(Trait.CAUTIOUS)) > CombatStyle.creeperSafetyMargin(none)
                        && CombatStyle.creeperSafetyMargin(none) > CombatStyle.creeperSafetyMargin(TraitView.of(Trait.RECKLESS)),
                "Cautious keeps farther from creepers than reckless");
        helper.assertFalse(CombatStyle.riptidesOnLand(TraitView.of(Trait.CAUTIOUS)), "Cautious only riptides in water");

        helper.assertTrue(CombatStyle.bowInaccuracy(TraitView.of(Trait.NEAR_SIGHTED)) > CombatStyle.bowInaccuracy(TraitView.of(Trait.CLUMSY))
                        && CombatStyle.bowInaccuracy(TraitView.of(Trait.CLUMSY)) > CombatStyle.bowInaccuracy(none)
                        && CombatStyle.bowInaccuracy(none) > CombatStyle.bowInaccuracy(TraitView.of(Trait.SHARP_EYED)),
                "Bow spread: near-sighted > clumsy > normal > sharp-eyed");
        helper.assertTrue(CombatStyle.huntRange(TraitView.of(Trait.NEAR_SIGHTED)) < CombatStyle.huntRange(none),
                "Near-sighted spots monsters closer");
        helper.assertTrue(CombatStyle.projectileWatchRange(TraitView.of(Trait.NEAR_SIGHTED)) < CombatStyle.projectileWatchRange(none),
                "Near-sighted notices arrows later");

        helper.assertTrue(CombatStyle.chaseLeash(TraitView.of(Trait.PROTECTIVE)) < CombatStyle.chaseLeash(none)
                        && CombatStyle.chaseLeash(none) < CombatStyle.chaseLeash(TraitView.of(Trait.INDEPENDENT)),
                "Protective stays close, independent roams far");
        helper.assertTrue(CombatStyle.unseenMemoryTicks(TraitView.of(Trait.VENGEFUL)) > CombatStyle.unseenMemoryTicks(none)
                        && CombatStyle.unseenMemoryTicks(none) > CombatStyle.unseenMemoryTicks(TraitView.of(Trait.FORGIVING)),
                "Vengeful holds a grudge, forgiving lets go");
        helper.succeed();
    }

    @GameTest
    public void nightOwlAndEarlyBirdFollowTheClock(GameTestHelper helper) {
        helper.assertTrue(CombatStyle.huntRange(TraitView.atNight(Trait.NIGHT_OWL)) > CombatStyle.huntRange(TraitView.of(Trait.NIGHT_OWL)),
                "Night owl is sharper at night");
        helper.assertTrue(CombatStyle.reactionTicks(TraitView.atNight(Trait.EARLY_BIRD)) > CombatStyle.reactionTicks(TraitView.atNight()),
                "Early bird is sluggish at night");
        helper.assertTrue(CombatStyle.reactionTicks(TraitView.of(Trait.EARLY_BIRD)) <= CombatStyle.reactionTicks(TraitView.of()),
                "Early bird is alert by day");
        helper.assertValueEqual(CombatStyle.huntRange(TraitView.atNight()), CombatStyle.huntRange(TraitView.of()),
                "No clock trait: day and night are the same");
        helper.succeed();
    }

    @GameTest
    public void hardyAndFrailChangeSurvival(GameTestHelper helper) {
        helper.assertValueEqual(SurvivalStyle.downedBonusSeconds(TraitView.of(Trait.HARDY)), 20, "hardy downed bonus");
        helper.assertValueEqual(SurvivalStyle.downedBonusSeconds(TraitView.of(Trait.FRAIL)), -10, "frail downed penalty");
        helper.assertValueEqual(SurvivalStyle.downedBonusSeconds(TraitView.withLevel(Trait.HARDY, TraitLevel.MORE)), 30,
                "more hardy downed bonus");
        helper.assertValueEqual(SurvivalStyle.downedBonusSeconds(TraitView.of()), 0, "no bonus");
        helper.assertTrue(SurvivalStyle.exhaustionScale(TraitView.of(Trait.HARDY)) < 1.0F, "Hardy gets hungry slower");
        helper.assertTrue(SurvivalStyle.exhaustionScale(TraitView.of(Trait.FRAIL)) > 1.0F, "Frail gets hungry faster");
        helper.assertValueEqual(SurvivalStyle.exhaustionScale(TraitView.of()), 1.0F, "normal hunger");
        helper.succeed();
    }
    // ---------- A7c: khẩu vị ----------

    @GameTest
    public void pickyAndGluttonousTaste(GameTestHelper helper) {
        TraitView picky = TraitView.of(Trait.PICKY);
        TraitView glutton = TraitView.of(Trait.GLUTTONOUS);
        TraitView normal = TraitView.of();
        ItemStack beef = new ItemStack(Items.BEEF);
        ItemStack steak = new ItemStack(Items.COOKED_BEEF);
        ItemStack flesh = new ItemStack(Items.ROTTEN_FLESH);
        ItemStack eye = new ItemStack(Items.SPIDER_EYE);

        helper.assertFalse(FoodTaste.willEat(beef, picky, 15), "Picky refuses raw beef when not starving");
        helper.assertTrue(FoodTaste.willEat(beef, picky, 6), "Picky eats raw beef when starving");
        helper.assertTrue(FoodTaste.willEat(steak, picky, 15), "Picky eats steak");
        helper.assertTrue(FoodTaste.willEat(beef, normal, 15), "Normal eats raw beef");

        helper.assertTrue(FoodTaste.willEat(flesh, glutton, 6), "Gluttonous eats rotten flesh when starving");
        helper.assertFalse(FoodTaste.willEat(flesh, glutton, 15), "Gluttonous skips rotten flesh when not starving");
        helper.assertFalse(FoodTaste.willEat(flesh, normal, 6), "Normal never eats rotten flesh");
        helper.assertFalse(FoodTaste.willEat(eye, glutton, 2), "Spider eye (poison) is never eaten");

        helper.assertTrue(FoodTaste.saturationBonus(true, picky) > 0.0F, "Picky enjoys fine food");
        helper.assertValueEqual(FoodTaste.saturationBonus(true, normal), 0.0F, "no bonus without Picky");
        helper.assertTrue(FoodTaste.eatsEarly(glutton) && !FoodTaste.eatsEarly(normal), "Gluttonous eats early");
        helper.assertTrue(SurvivalStyle.exhaustionScale(glutton) > 1.0F, "Gluttonous gets hungry faster");
        helper.succeed();
    }
    // ---------- A8a: cửa ----------

    // Nền đá 5×7, tường cao 2 ở z = 3, chừa ô (2, 3) cho cửa / cổng.
    private static void doorWall(GameTestHelper helper, net.minecraft.world.level.block.state.BlockState lower, net.minecraft.world.level.block.state.BlockState upper) {
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
            if (x != 2) {
                helper.setBlock(x, 1, 3, Blocks.STONE);
                helper.setBlock(x, 2, 3, Blocks.STONE);
            }
        }
        helper.setBlock(2, 1, 3, lower);
        helper.setBlock(2, 2, 3, upper);
    }

    private static net.minecraft.world.level.block.state.BlockState doorHalf(net.minecraft.world.level.block.Block door, boolean upper) {
        return door.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.NORTH)
                .setValue(net.minecraft.world.level.block.DoorBlock.HALF, upper
                        ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER
                        : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER);
    }

    // Đường tới bên kia tường có đi qua ô cửa (2, 1, 3) không.
    private static boolean pathGoesThroughDoor(GameTestHelper helper, SoulfellowEntity companion) {
        net.minecraft.world.level.pathfinder.Path path = companion.getNavigation().createPath(helper.absolutePos(new BlockPos(2, 1, 5)), 0);
        if (path == null) {
            return false;
        }
        BlockPos door = helper.absolutePos(new BlockPos(2, 1, 3));
        for (int i = 0; i < path.getNodeCount(); i++) {
            net.minecraft.world.level.pathfinder.Node node = path.getNode(i);
            if (node.x == door.getX() && node.y == door.getY() && node.z == door.getZ()) {
                return true;
            }
        }
        return false;
    }

    @GameTest
    public void companionPathsThroughWoodenDoor(GameTestHelper helper) {
        doorWall(helper, doorHalf(Blocks.OAK_DOOR, false), doorHalf(Blocks.OAK_DOOR, true));
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 2, 1, 1);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(pathGoesThroughDoor(helper, companion), "A closed wooden door is passable (companion opens it)");
            helper.succeed();
        });
    }

    @GameTest
    public void companionPathsThroughFenceGate(GameTestHelper helper) {
        net.minecraft.world.level.block.state.BlockState gate = Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, net.minecraft.core.Direction.NORTH);
        doorWall(helper, gate, Blocks.AIR.defaultBlockState());
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 2, 1, 1);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(pathGoesThroughDoor(helper, companion), "A closed fence gate is passable (companion opens it)");
            helper.succeed();
        });
    }

    @GameTest
    public void ironDoorBlocksWithoutRedstone(GameTestHelper helper) {
        doorWall(helper, doorHalf(Blocks.IRON_DOOR, false), doorHalf(Blocks.IRON_DOOR, true));
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 2, 1, 1);
        helper.runAfterDelay(20, () -> {
            helper.assertFalse(pathGoesThroughDoor(helper, companion), "A closed iron door cannot be opened by hand");
            helper.succeed();
        });
    }

    @GameTest
    public void doorAccessOpensAndClosesLikeAPlayer(GameTestHelper helper) {
        doorWall(helper, doorHalf(Blocks.OAK_DOOR, false), doorHalf(Blocks.OAK_DOOR, true));
        helper.setBlock(0, 1, 3, doorHalf(Blocks.IRON_DOOR, false));
        helper.setBlock(0, 2, 3, doorHalf(Blocks.IRON_DOOR, true));
        helper.setBlock(4, 1, 3, Blocks.OAK_FENCE_GATE.defaultBlockState());
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 2, 1, 1);
        BlockPos wood = helper.absolutePos(new BlockPos(2, 1, 3));
        BlockPos iron = helper.absolutePos(new BlockPos(0, 1, 3));
        BlockPos gate = helper.absolutePos(new BlockPos(4, 1, 3));
        net.minecraft.world.level.Level level = helper.getLevel();

        helper.assertTrue(com.tranquoc.soulfellow.ai.DoorAccess.isClosedOpenable(level.getBlockState(wood)), "wooden door is openable");
        helper.assertTrue(com.tranquoc.soulfellow.ai.DoorAccess.setOpen(companion, wood, true), "opens wooden door");
        helper.assertTrue(level.getBlockState(wood).getValue(net.minecraft.world.level.block.DoorBlock.OPEN), "wooden door is open");
        helper.assertTrue(level.getBlockState(wood.above()).getValue(net.minecraft.world.level.block.DoorBlock.OPEN), "upper half follows");
        com.tranquoc.soulfellow.ai.DoorAccess.setOpen(companion, wood, false);
        helper.assertFalse(level.getBlockState(wood).getValue(net.minecraft.world.level.block.DoorBlock.OPEN), "wooden door closed again");

        helper.assertFalse(com.tranquoc.soulfellow.ai.DoorAccess.isClosedOpenable(level.getBlockState(iron)), "iron door is not openable by hand");
        helper.assertFalse(com.tranquoc.soulfellow.ai.DoorAccess.setOpen(companion, iron, true), "cannot open iron door");
        helper.assertFalse(level.getBlockState(iron).getValue(net.minecraft.world.level.block.DoorBlock.OPEN), "iron door stays shut");

        helper.assertTrue(com.tranquoc.soulfellow.ai.DoorAccess.setOpen(companion, gate, true), "opens fence gate");
        helper.assertTrue(level.getBlockState(gate).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN), "fence gate is open");
        helper.succeed();
    }
    // ---------- A8b: bơi, lặn, lấy hơi ----------

    @GameTest
    public void waterTraitsChangeBreathAndPaths(GameTestHelper helper) {
        TraitView normal = TraitView.of();
        TraitView lover = TraitView.of(Trait.WATER_LOVING);
        TraitView hater = TraitView.of(Trait.HYDROPHOBIC);
        float base = SurvivalStyle.surfaceAirFraction(normal);
        helper.assertTrue(SurvivalStyle.surfaceAirFraction(lover) < base, "Water-loving stays down longer");
        helper.assertTrue(SurvivalStyle.surfaceAirFraction(hater) > base, "Hydrophobic surfaces earlier");
        helper.assertValueEqual(SurvivalStyle.waterPathMalus(normal), 8.0F, "normal water malus like vanilla");
        helper.assertTrue(SurvivalStyle.waterPathMalus(hater) > 8.0F, "Hydrophobic avoids water");
        helper.assertTrue(SurvivalStyle.waterPathMalus(lover) < 8.0F, "Water-loving does not mind water");
        helper.assertTrue(SurvivalStyle.swimSpeedScale(lover) > SurvivalStyle.swimSpeedScale(normal), "Water-loving swims faster");
        helper.succeed();
    }

    // Hồ 3×3 sâu 5 ô, trần đá che kín trừ một góc thông lên.
    private static void flooded(GameTestHelper helper) {
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
                for (int y = 1; y <= 6; y++) {
                    boolean wall = x == 0 || x == 4 || z == 0 || z == 4;
                    helper.setBlock(x, y, z, wall ? Blocks.STONE : Blocks.WATER);
                }
            }
        }
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                if (!(x == 3 && z == 3)) {
                    helper.setBlock(x, 6, z, Blocks.STONE); // trần
                }
            }
        }
        helper.setBlock(3, 6, 3, Blocks.WATER);
        helper.setBlock(3, 7, 3, Blocks.AIR);
    }

    @GameTest
    public void findsTheGapToBreathe(GameTestHelper helper) {
        flooded(helper);
        BlockPos spot = com.tranquoc.soulfellow.ai.CompanionBreathGoal.findAirSpot(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)));
        helper.assertTrue(spot != null && spot.equals(helper.absolutePos(new BlockPos(3, 6, 3))), "Finds the only gap in the ceiling, got " + spot);
        helper.succeed();
    }

    @GameTest(maxTicks = 300)
    public void companionSwimsUpForAir(GameTestHelper helper) {
        flooded(helper);
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = helper.spawn(ModEntities.SOULFELLOW, 1, 1, 1);
        companion.bindTo(owner);
        companion.setAirSupply(60); // còn 3 giây hơi
        helper.succeedWhen(() -> {
            helper.assertTrue(companion.isAlive(), "Companion must not drown");
            helper.assertTrue(companion.getAirSupply() >= 100, "Companion reached air, air " + companion.getAirSupply());
        });
    }

    // ---------- Việc đầu game (chặt cây, đào đá, chế đồ) ----------

    @GameTest
    public void workChatIntents(GameTestHelper helper) {
        java.util.function.Function<String, com.tranquoc.soulfellow.command.ChatCommands.Intent> p =
                t -> com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(t));
        helper.assertTrue(p.apply("đi chặt cây đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.WORK, "chặt cây = WORK");
        helper.assertTrue(p.apply("đào đá") == com.tranquoc.soulfellow.command.ChatCommands.Intent.WORK, "đào đá = WORK");
        helper.assertTrue(p.apply("nghỉ đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.WORK_STOP, "nghỉ đi = WORK_STOP");
        helper.assertTrue(p.apply("chỉ đi theo thôi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.WORK_STOP, "chỉ đi theo = WORK_STOP");
        helper.assertTrue(p.apply("đi theo mình") == com.tranquoc.soulfellow.command.ChatCommands.Intent.FOLLOW, "đi theo = FOLLOW");
        helper.succeed();
    }

    @GameTest
    public void craftsWoodenPickaxeFromLogs(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        companion.getBag().addItem(new ItemStack(Items.OAK_LOG, 3));
        ItemStack made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(companion, helper.getLevel());
        helper.assertTrue(made.is(Items.WOODEN_PICKAXE), "First craft should be a wooden pickaxe, got " + made);
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.pickaxeLevel(companion) == 1, "Has a wooden pickaxe");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(companion.getBag(), s -> s.is(Items.CRAFTING_TABLE)) == 1,
                "Made a crafting table on the way");
        helper.succeed();
    }

    @GameTest
    public void craftsStoneGearAndFurnace(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.STICK, 4));
        companion.getBag().addItem(new ItemStack(Items.COBBLESTONE, 14));
        for (int i = 0; i < 8; i++) {
            if (com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(companion, helper.getLevel()).isEmpty()) {
                break;
            }
        }
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.stoneAgeDone(companion),
                "Stone pickaxe, stone axe and furnace should be made");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(companion.getBag(),
                s -> s.is(net.minecraft.tags.ItemTags.SWORDS)) == 0, "No wooden or stone sword");
        helper.succeed();
    }

    @GameTest
    public void craftsCopperGearAndShield(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.getBag().addItem(new ItemStack(Items.STONE_AXE));
        companion.getBag().addItem(new ItemStack(Items.FURNACE));
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.STICK, 8));
        companion.getBag().addItem(new ItemStack(Items.COPPER_INGOT, 32));
        companion.getBag().addItem(new ItemStack(Items.IRON_INGOT, 1));
        companion.getBag().addItem(new ItemStack(Items.OAK_PLANKS, 6));
        for (int i = 0; i < 12; i++) {
            if (com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(companion, helper.getLevel()).isEmpty()) {
                break;
            }
        }
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.isDone(companion),
                "Copper sword, pickaxe, axe, armor and a shield should be made, copper left "
                        + com.tranquoc.soulfellow.entity.CompanionProgression.copperNeeded(companion));
        helper.succeed();
    }

    @GameTest
    public void prefersCopperSwordOverStoneAxe(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, 2, 1, 1);
        companion.setTarget(zombie);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
        companion.getBag().setItem(0, new ItemStack(Items.COPPER_SWORD));
        companion.getWeaponSwitcher().chooseWeapon(2.0);
        helper.assertTrue(companion.getMainHandItem().is(Items.COPPER_SWORD), "Copper sword beats the stone axe over time");
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.getBag().setItem(0, new ItemStack(Items.STONE_AXE));
        companion.getWeaponSwitcher().chooseWeapon(2.0);
        helper.assertTrue(companion.getMainHandItem().is(Items.STONE_AXE), "Without a good sword, fight with the stone axe");
        helper.succeed();
    }

    @GameTest
    public void placesFurnaceAndLoadsOre(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.getBag().addItem(new ItemStack(Items.FURNACE));
        companion.getBag().addItem(new ItemStack(Items.RAW_COPPER, 8));
        companion.getBag().addItem(new ItemStack(Items.COAL, 1));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.placeFurnace(companion, helper.getLevel()),
                "Furnace placed next to the companion");
        var furnace = com.tranquoc.soulfellow.entity.CompanionProgression.placedFurnace(companion);
        helper.assertTrue(furnace != null, "Furnace block entity exists");
        helper.assertTrue(furnace.getItem(0).is(Items.RAW_COPPER) && furnace.getItem(0).getCount() == 8, "8 raw copper loaded");
        helper.assertTrue(furnace.getItem(1).is(Items.COAL), "Coal as fuel");
        helper.succeed();
    }

    @GameTest
    public void makesCharcoalWhenNoCoal(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.getBag().addItem(new ItemStack(Items.STONE_AXE));
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.STICK, 8));
        companion.getBag().addItem(new ItemStack(Items.FURNACE));
        companion.getBag().addItem(new ItemStack(Items.RAW_IRON, 8));
        companion.getBag().addItem(new ItemStack(Items.OAK_LOG, 4));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.placeFurnace(companion, helper.getLevel()),
                "Furnace placed");
        var furnace = com.tranquoc.soulfellow.entity.CompanionProgression.placedFurnace(companion);
        helper.assertTrue(furnace.getItem(0).is(Items.OAK_LOG), "No coal: burn a log into charcoal first, got " + furnace.getItem(0));
        helper.assertTrue(!furnace.getItem(1).isEmpty(), "Some wood fuel loaded");
        helper.succeed();
    }

    @GameTest
    public void burnsSaplingsWhenPlenty(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.getBag().addItem(new ItemStack(Items.FURNACE));
        companion.getBag().addItem(new ItemStack(Items.RAW_COPPER, 4));
        companion.getBag().addItem(new ItemStack(Items.OAK_SAPLING, 12));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.placeFurnace(companion, helper.getLevel()),
                "Furnace placed");
        var furnace = com.tranquoc.soulfellow.entity.CompanionProgression.placedFurnace(companion);
        helper.assertTrue(furnace.getItem(1).is(Items.OAK_SAPLING) && furnace.getItem(1).getCount() == 8,
                "4 ore need 8 saplings, got " + furnace.getItem(1));
        helper.assertTrue(furnace.getItem(0).is(Items.RAW_COPPER) && furnace.getItem(0).getCount() == 4, "4 raw copper loaded");
        helper.succeed();
    }

    @GameTest
    public void makesTorchesFirstWhenCoal(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.OAK_PLANKS, 20));
        companion.getBag().addItem(new ItemStack(Items.CHARCOAL, 1));
        ItemStack made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(companion, helper.getLevel());
        helper.assertTrue(made.is(Items.TORCH) && made.getCount() == 4, "Charcoal + stick = 4 torches first, got " + made);
        helper.succeed();
    }

    @GameTest
    public void shelterPlanLeavesDoor(GameTestHelper helper) {
        BlockPos center = helper.absolutePos(new BlockPos(5, 1, 5));
        var door = net.minecraft.core.Direction.EAST;
        List<BlockPos> plan = com.tranquoc.soulfellow.ai.CompanionShelterGoal.plan(center, door);
        helper.assertTrue(plan.size() == 39, "30 wall blocks + 9 roof blocks, got " + plan.size());
        BlockPos doorPos = com.tranquoc.soulfellow.ai.CompanionShelterGoal.doorLower(center, door);
        helper.assertFalse(plan.contains(doorPos) || plan.contains(doorPos.above()), "Door is left open until the owner is in");
        helper.assertTrue(doorPos.equals(center.east(2)), "Door is in the wall facing the owner");
        helper.succeed();
    }

    @GameTest
    public void shelterChatIntent(GameTestHelper helper) {
        java.util.function.Function<String, com.tranquoc.soulfellow.command.ChatCommands.Intent> p =
                t -> com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(t));
        helper.assertTrue(p.apply("trú đêm thôi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.SHELTER, "trú đêm");
        helper.assertTrue(p.apply("dựng chòi đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.SHELTER, "dựng chòi");
        helper.assertTrue(p.apply("cắm trại") == com.tranquoc.soulfellow.command.ChatCommands.Intent.CAMP, "cắm trại vẫn là CAMP");
        helper.succeed();
    }

    @GameTest
    public void craftsCampfire(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.OAK_LOG, 3));
        companion.getBag().addItem(new ItemStack(Items.STICK, 3));
        companion.getBag().addItem(new ItemStack(Items.COAL, 1));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.craftCampfire(companion, helper.getLevel()),
                "3 sticks + coal + 3 logs = campfire");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(companion.getBag(), s -> s.is(Items.CAMPFIRE)) == 1,
                "Campfire in the bag");
        helper.succeed();
    }

    @GameTest
    public void naturalTreeOnlyWithGameLeaves(GameTestHelper helper) {
        floor(helper);
        for (int y = 1; y <= 3; y++) {
            helper.setBlock(1, y, 1, Blocks.OAK_LOG);
        }
        helper.setBlock(1, 4, 1, Blocks.OAK_LEAVES.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        BlockPos log = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionWorkGoal.isNaturalTree(helper.getLevel(), log),
                "Player-placed leaves: not a natural tree");
        helper.setBlock(1, 4, 1, Blocks.OAK_LEAVES.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, false));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionWorkGoal.isNaturalTree(helper.getLevel(), log),
                "Game leaves: natural tree");
        helper.succeed();
    }

    @GameTest
    public void minesOnlyExposedDryStone(GameTestHelper helper) {
        floor(helper);
        BlockPos stone = helper.absolutePos(new BlockPos(1, 0, 1));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionWorkGoal.isMineable(helper.getLevel(), stone,
                helper.getLevel().getBlockState(stone), null), "Stone with air above is mineable");
        helper.setBlock(2, 0, 1, Blocks.COBBLESTONE);
        BlockPos cobble = helper.absolutePos(new BlockPos(2, 0, 1));
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionWorkGoal.isMineable(helper.getLevel(), cobble,
                helper.getLevel().getBlockState(cobble), null), "Cobblestone is not natural stone");
        helper.setBlock(1, 1, 2, Blocks.WATER);
        BlockPos wet = helper.absolutePos(new BlockPos(1, 0, 2));
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionWorkGoal.isMineable(helper.getLevel(), wet,
                helper.getLevel().getBlockState(wet), null), "Stone next to water is left alone");
        helper.succeed();
    }

    @GameTest
    public void breakTimeLikePlayer(GameTestHelper helper) {
        helper.setBlock(1, 1, 1, Blocks.OAK_LOG);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var state = helper.getLevel().getBlockState(pos);
        float hand = com.tranquoc.soulfellow.ai.CompanionWorkGoal.destroyDelta(helper.getLevel(), pos, state, ItemStack.EMPTY, true);
        helper.assertTrue(Math.abs(hand - 1.0F / 60.0F) < 1.0E-4F, "Bare hand on a log: 3 seconds, got " + hand);
        float axe = com.tranquoc.soulfellow.ai.CompanionWorkGoal.destroyDelta(helper.getLevel(), pos, state, new ItemStack(Items.STONE_AXE), true);
        helper.assertTrue(axe > hand * 3.0F, "Stone axe is much faster");
        helper.succeed();
    }

    // ---------- Vai trò khi có từ 2 com ----------

    private static List<SoulfellowEntity> team(GameTestHelper helper, Player owner, int size) {
        List<SoulfellowEntity> list = new java.util.ArrayList<>();
        SoulfellowEntity first = ownedCompanion(helper, owner);
        first.setCommand(Command.FOLLOW);
        list.add(first);
        int[][] spots = {{2, 2}, {1, 2}, {2, 1}};
        for (int i = 1; i < size; i++) {
            SoulfellowEntity more = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, spots[i - 1][0], 1, spots[i - 1][1]);
            more.bindTo(owner);
            more.setCommand(Command.FOLLOW);
            list.add(more);
        }
        for (int round = 0; round < 2; round++) {
            for (SoulfellowEntity c : list) {
                com.tranquoc.soulfellow.ai.CompanionRoles.update(c);
            }
        }
        return list;
    }

    private static long countRole(List<SoulfellowEntity> team, com.tranquoc.soulfellow.entity.CompanionRole role) {
        return team.stream().filter(c -> c.getRole() == role).count();
    }

    @GameTest
    public void roleChatIntents(GameTestHelper helper) {
        java.util.function.Function<String, com.tranquoc.soulfellow.command.ChatCommands.Intent> p =
                t -> com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(t));
        helper.assertTrue(p.apply("làm thợ mỏ nhé") == com.tranquoc.soulfellow.command.ChatCommands.Intent.ROLE_MINER, "thợ mỏ");
        helper.assertTrue(p.apply("làm thợ xây đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.ROLE_BUILDER, "thợ xây");
        helper.assertTrue(p.apply("tự chia việc đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.ROLE_AUTO, "tự chia");
        helper.assertTrue(p.apply("làm hộ vệ") == com.tranquoc.soulfellow.command.ChatCommands.Intent.ROLE_GUARD, "hộ vệ");
        helper.assertTrue(p.apply("bỏ vai trò") == com.tranquoc.soulfellow.command.ChatCommands.Intent.ROLE_GUARD, "bỏ vai trò = Hộ vệ");
        helper.assertTrue(p.apply("làm việc đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.WORK, "làm việc vẫn là WORK");
        helper.assertTrue(p.apply("dựng chòi đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.SHELTER, "dựng chòi vẫn là SHELTER");
        // Beta 2: trò nhập vai (Huy hiệu nhân vật)
        helper.assertTrue(p.apply("ta chơi trò nhập vai đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.ROLEPLAY, "nhập vai");
        helper.succeed();
    }

    @GameTest
    public void rolePlayFollowsTraits(GameTestHelper helper) {
        var cls = com.tranquoc.soulfellow.entity.CombatClass.class;
        var brave = com.tranquoc.soulfellow.personality.TraitView.of(com.tranquoc.soulfellow.personality.Trait.BRAVE,
                com.tranquoc.soulfellow.personality.Trait.HARDY);
        var healer = com.tranquoc.soulfellow.personality.TraitView.of(com.tranquoc.soulfellow.personality.Trait.FORGIVING,
                com.tranquoc.soulfellow.personality.Trait.GENEROUS);
        helper.assertTrue(com.tranquoc.soulfellow.ai.RolePlay.traitScore(brave, com.tranquoc.soulfellow.entity.CombatClass.WARRIOR)
                > com.tranquoc.soulfellow.ai.RolePlay.traitScore(brave, com.tranquoc.soulfellow.entity.CombatClass.MAGE), "dũng cảm thích Chiến binh");
        helper.assertTrue(com.tranquoc.soulfellow.ai.RolePlay.traitScore(healer, com.tranquoc.soulfellow.entity.CombatClass.PRIEST)
                > com.tranquoc.soulfellow.ai.RolePlay.traitScore(healer, com.tranquoc.soulfellow.entity.CombatClass.WARRIOR), "bao dung thích Thầy tu");
        helper.assertTrue(com.tranquoc.soulfellow.registry.ModItems.BADGES.size() == cls.getEnumConstants().length - 1, "đủ Huy hiệu");
        helper.succeed();
    }

    @GameTest
    public void autoSplitFollowsTraits(GameTestHelper helper) {
        var none = com.tranquoc.soulfellow.entity.CompanionRole.NONE;
        var miner = com.tranquoc.soulfellow.entity.CompanionRole.MINER;
        var builder = com.tranquoc.soulfellow.entity.CompanionRole.BUILDER;
        List<TraitView> traits = List.of(TraitView.of(Trait.DILIGENT, Trait.SHARP_EYED), TraitView.of(Trait.HANDY, Trait.TIDY));
        var split = com.tranquoc.soulfellow.ai.CompanionRoles.autoSplit(traits, List.of(none, none), false, false);
        helper.assertTrue(split.equals(List.of(miner, builder)), "Diligent + Sharp-eyed mines, Handy + Tidy builds, got " + split);
        split = com.tranquoc.soulfellow.ai.CompanionRoles.autoSplit(traits, List.of(none, none), true, false);
        helper.assertTrue(split.equals(List.of(miner, com.tranquoc.soulfellow.entity.CompanionRole.GUARD)),
                "Owner already chose a Builder: the other becomes a Guard, got " + split);
        split = com.tranquoc.soulfellow.ai.CompanionRoles.autoSplit(List.of(TraitView.of(), TraitView.of()),
                List.of(builder, none), false, false);
        helper.assertTrue(split.equals(List.of(builder, miner)), "Current Builder keeps the role, got " + split);
        helper.succeed();
    }

    @GameTest
    public void singleCompanionDoesEverything(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = team(helper, owner, 1).get(0);
        helper.assertTrue(c.getTeamSize() == 1 && c.hasBuildDuty() && c.hasMineDuty() && c.worksInTeam(),
                "One companion builds, digs and works");
        helper.assertTrue(c.getActiveRole() == com.tranquoc.soulfellow.entity.CompanionRole.NONE
                && c.getShownRole() == com.tranquoc.soulfellow.entity.CompanionRole.NONE, "No role shown when alone");
        helper.succeed();
    }

    @GameTest
    public void twoCompanionsSplitRoles(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        List<SoulfellowEntity> t = team(helper, owner, 2);
        helper.assertTrue(countRole(t, com.tranquoc.soulfellow.entity.CompanionRole.BUILDER) == 1
                && countRole(t, com.tranquoc.soulfellow.entity.CompanionRole.MINER) == 1, "One Builder and one Miner");
        for (SoulfellowEntity c : t) {
            boolean builder = c.getRole() == com.tranquoc.soulfellow.entity.CompanionRole.BUILDER;
            helper.assertTrue(c.hasBuildDuty() == builder && c.hasMineDuty() == !builder, "Builder builds, Miner digs");
            helper.assertTrue(c.worksInTeam() && c.getShownRole() == c.getRole(), "Both work, role shown by the name");
        }
        helper.succeed();
    }

    @GameTest
    public void thirdCompanionOnlyFollows(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        List<SoulfellowEntity> t = team(helper, owner, 3);
        helper.assertTrue(countRole(t, com.tranquoc.soulfellow.entity.CompanionRole.GUARD) == 1, "Third companion is a Guard");
        helper.assertTrue(countRole(t, com.tranquoc.soulfellow.entity.CompanionRole.NONE) == 0, "Nobody is left without a role");
        for (SoulfellowEntity c : t) {
            if (c.getRole() == com.tranquoc.soulfellow.entity.CompanionRole.GUARD) {
                helper.assertTrue(!c.worksInTeam() && !c.hasBuildDuty() && !c.hasMineDuty(),
                        "Guard: follows, guards, picks up; no daytime work");
                helper.assertTrue(c.getShownRole() == com.tranquoc.soulfellow.entity.CompanionRole.GUARD, "[Guard] by the name");
            }
        }
        helper.succeed();
    }

    @GameTest
    public void missingBuilderIsCovered(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        List<SoulfellowEntity> t = team(helper, owner, 2);
        for (SoulfellowEntity c : t) {
            c.setRole(com.tranquoc.soulfellow.entity.CompanionRole.MINER, true);
        }
        for (int round = 0; round < 2; round++) {
            for (SoulfellowEntity c : t) {
                com.tranquoc.soulfellow.ai.CompanionRoles.update(c);
            }
        }
        helper.assertTrue(t.stream().filter(SoulfellowEntity::hasBuildDuty).count() == 1, "Someone still builds the shelter");
        helper.assertTrue(t.stream().filter(SoulfellowEntity::hasMineDuty).count() == 1, "One Miner digs the staircase");
        helper.assertTrue(t.stream().noneMatch(c -> c.hasBuildDuty() && c.hasMineDuty()), "Not the same companion");
        helper.assertTrue(t.stream().allMatch(c -> c.getRole() == com.tranquoc.soulfellow.entity.CompanionRole.MINER),
                "Owner's choice is kept");
        helper.succeed();
    }

    @GameTest
    public void roleIsSaved(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.setRole(com.tranquoc.soulfellow.entity.CompanionRole.BUILDER, true);
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(copy.getRole() == com.tranquoc.soulfellow.entity.CompanionRole.BUILDER && copy.isRoleManual(),
                "Role and owner's choice survive saving");
        helper.succeed();
    }

    // ---------- Đuốc trên vách, Bánh mì từ Kiện rơm, thanh hảo cảm ----------

    @GameTest
    public void torchOnlyOnWalls(GameTestHelper helper) {
        floor(helper);
        helper.setBlock(1, 1, 1, Blocks.STONE);
        BlockPos byWall = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionWorkGoal.wallTorch(helper.getLevel(), byWall) != null,
                "Torch goes on the wall next to stone");
        BlockPos open = helper.absolutePos(new BlockPos(3, 1, 3));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionWorkGoal.wallTorch(helper.getLevel(), open) == null,
                "No wall: no torch on the floor");
        helper.succeed();
    }

    @GameTest
    public void breadFromHayBale(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.HAY_BLOCK));
        var bag = companion.getBag();
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.makeBread(companion, helper.getLevel(), 8),
                "Hay bale taken apart");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, s -> s.is(Items.WHEAT)) == 9, "9 wheat");
        com.tranquoc.soulfellow.entity.CompanionCrafting.makeBread(companion, helper.getLevel(), 8);
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, s -> s.is(Items.BREAD)) == 1
                && com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, s -> s.is(Items.WHEAT)) == 6,
                "3 wheat make 1 bread at the table");
        bag.addItem(new ItemStack(Items.COOKED_BEEF, 8));
        helper.assertFalse(com.tranquoc.soulfellow.entity.CompanionCrafting.makeBread(companion, helper.getLevel(), 8),
                "Enough food: no more bread");
        helper.succeed();
    }

    @GameTest
    public void braceletShowsAffinityBar(GameTestHelper helper) {
        ItemStack stack = bracelet(UUID.randomUUID(), 1);
        helper.assertFalse(stack.getItem().isBarVisible(stack), "No affinity known yet: no bar");
        BondBraceletItem.updateAffinity(stack, 0);
        helper.assertTrue(stack.getItem().isBarVisible(stack) && stack.getItem().getBarWidth(stack) == 0, "Empty bar at 0");
        int[] th = com.tranquoc.soulfellow.config.SoulfellowConfig.get().bond.tierThresholds;
        BondBraceletItem.updateAffinity(stack, (th[1] + th[2]) / 2);
        int width = stack.getItem().getBarWidth(stack);
        helper.assertTrue(width > 0 && width < 13, "Half way to the next tier, got " + width);
        BondBraceletItem.updateAffinity(stack, 1000);
        helper.assertTrue(stack.getItem().getBarWidth(stack) == 13, "Max affinity: full bar");
        helper.succeed();
    }

    // ---------- Giường rơm ----------

    @GameTest
    public void craftsStrawBedsFromHay(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.HAY_BLOCK, 3));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.craftStrawBeds(companion, helper.getLevel()),
                "3 hay bales in a row make straw beds");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(companion.getBag(), s -> s.is(Items.STRAW_BED)) == 4
                && com.tranquoc.soulfellow.entity.CompanionCrafting.count(companion.getBag(), s -> s.is(Items.HAY_BLOCK)) == 0,
                "4 straw beds, hay used up");
        helper.assertFalse(com.tranquoc.soulfellow.entity.CompanionCrafting.craftStrawBeds(companion, helper.getLevel()),
                "Enough beds: no more");
        helper.succeed();
    }

    @GameTest
    public void bedSlotsAvoidStairsAndFire(GameTestHelper helper) {
        BlockPos center = helper.absolutePos(new BlockPos(5, 1, 5));
        var door = net.minecraft.core.Direction.EAST;
        var slots = com.tranquoc.soulfellow.ai.CompanionSleepGoal.bedSlots(center, door);
        BlockPos fire = com.tranquoc.soulfellow.ai.CompanionShelterGoal.campfirePos(center, door);
        for (BlockPos[] slot : slots) {
            helper.assertTrue(slot[1].equals(slot[0].relative(door)), "Head is one block from the foot, toward the door");
            for (BlockPos pos : slot) {
                helper.assertFalse(pos.equals(fire), "Not on the campfire");
                for (int k = 0; k < 3; k++) {
                    helper.assertFalse(pos.equals(com.tranquoc.soulfellow.ai.CompanionShelterGoal.cell(center, door, 1 - k, -1)),
                            "Not on the staircase row");
                }
                helper.assertTrue(Math.abs(pos.getX() - center.getX()) <= 1 && Math.abs(pos.getZ() - center.getZ()) <= 1,
                        "Inside the shelter");
            }
        }
        helper.succeed();
    }

    // ---------- Thấy quặng ----------

    @GameTest
    public void oreInCeilingIsMineable(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                helper.setBlock(x, 3, z, Blocks.STONE);
                helper.setBlock(x, 4, z, Blocks.STONE);
            }
        }
        helper.setBlock(2, 3, 2, Blocks.IRON_ORE);
        BlockPos ore = helper.absolutePos(new BlockPos(2, 3, 2));
        BlockPos stone = helper.absolutePos(new BlockPos(1, 3, 1));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionWorkGoal.isMineableOre(helper.getLevel(), ore,
                helper.getLevel().getBlockState(ore), null), "Ore showing only from below (ceiling) is mined like a player");
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionWorkGoal.isMineable(helper.getLevel(), stone,
                helper.getLevel().getBlockState(stone), null), "Plain stone ceiling is left alone");
        helper.succeed();
    }

    // ---------- Thợ mỏ chia thỏi ----------

    @GameTest
    public void minerSharesSpareIngots(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        List<SoulfellowEntity> t = team(helper, owner, 2);
        SoulfellowEntity miner = t.get(0);
        SoulfellowEntity builder = t.get(1);
        miner.setRole(com.tranquoc.soulfellow.entity.CompanionRole.MINER, true);
        builder.setRole(com.tranquoc.soulfellow.entity.CompanionRole.BUILDER, true);
        miner.getBag().clearContent();
        builder.getBag().clearContent();
        int own = com.tranquoc.soulfellow.entity.CompanionProgression.copperNeeded(miner);
        miner.getBag().addItem(new ItemStack(Items.COPPER_INGOT, own + 5));
        miner.getBag().addItem(new ItemStack(Items.IRON_INGOT, 3));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionShareGoal.copperToGive(miner, builder) == 5,
                "Miner keeps what its own gear needs and shares the rest");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionShareGoal.ironToGive(miner, builder) == 1,
                "One iron for the Builder's shield");
        builder.getBag().addItem(new ItemStack(Items.IRON_INGOT));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionShareGoal.ironToGive(miner, builder) == 0,
                "Builder already has iron: none");
        helper.succeed();
    }

    // ---------- Đặt khối lên cỏ, hoa ----------

    @GameTest
    public void placesOverGrassAndFlowers(GameTestHelper helper) {
        floor(helper);
        // Hoa, cỏ chỉ sống trên đất: nền đá thì đặt khối bên cạnh là hoa vỡ mất (game cập nhật khối láng giềng).
        helper.setBlock(1, 0, 1, Blocks.GRASS_BLOCK);
        helper.setBlock(2, 0, 1, Blocks.GRASS_BLOCK);
        helper.setBlock(1, 1, 1, Blocks.POPPY);
        helper.setBlock(2, 1, 1, Blocks.SHORT_GRASS);
        helper.setBlock(3, 1, 1, Blocks.STONE);
        var level = helper.getLevel();
        BlockPos flower = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos grass = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos stone = helper.absolutePos(new BlockPos(3, 1, 1));
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.isPlant(level, flower, level.getBlockState(flower)),
                "Poppy is a plant to knock off first");
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.isPlant(level, grass, level.getBlockState(grass)),
                "Short grass is knocked off too (drops seeds), not built over");
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.freeToPlace(level, flower), "Can build where a flower grows");
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.freeToPlace(level, grass), "Can build over grass");
        helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.freeToPlace(level, stone), "Not over stone");
        helper.succeed();
    }

    @GameTest
    public void teamSharesBlocksAndSpareTools(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        List<SoulfellowEntity> t = team(helper, owner, 2);
        SoulfellowEntity miner = t.get(0);
        SoulfellowEntity builder = t.get(1);
        miner.setRole(com.tranquoc.soulfellow.entity.CompanionRole.MINER, true);
        builder.setRole(com.tranquoc.soulfellow.entity.CompanionRole.BUILDER, true);
        miner.getBag().clearContent();
        builder.getBag().clearContent();
        miner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        builder.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        miner.getBag().addItem(new ItemStack(Items.COBBLESTONE, 40));
        var offer = com.tranquoc.soulfellow.ai.CompanionShareGoal.offerTo(miner, builder);
        helper.assertTrue(offer != null && offer.amount() == 40 - com.tranquoc.soulfellow.ai.CompanionShareGoal.BLOCK_KEEP,
                "Miner keeps 16 cobblestone and passes the rest to the Builder");
        miner.getBag().clearContent();
        miner.getBag().addItem(new ItemStack(Items.IRON_PICKAXE));
        miner.getBag().addItem(new ItemStack(Items.STONE_PICKAXE));
        offer = com.tranquoc.soulfellow.ai.CompanionShareGoal.offerTo(miner, builder);
        helper.assertTrue(offer != null && miner.getBag().getItem(offer.slot()).is(Items.STONE_PICKAXE),
                "Spare stone pickaxe goes to the companion without one; the iron one is kept");
        builder.getBag().addItem(new ItemStack(Items.DIAMOND_PICKAXE));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionShareGoal.offerTo(miner, builder) == null,
                "Receiver already has a better pickaxe: nothing to give");
        helper.succeed();
    }

    // ---------- Khung Task (Beta 1, PSS-TSK-1) ----------

    @GameTest
    public void taskSurvivesReload(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        var recover = c.tasks().getOrCreate(com.tranquoc.soulfellow.task.TaskTypes.RECOVER);
        BlockPos a = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos b = helper.absolutePos(new BlockPos(1, 2, 1));
        recover.placed.add(a);
        recover.placed.add(b);
        recover.shelterCenter = helper.absolutePos(new BlockPos(2, 1, 1));
        recover.dugPos = helper.absolutePos(new BlockPos(2, 0, 1));
        c.tasks().getOrCreate(com.tranquoc.soulfellow.task.TaskTypes.AIR_POCKET).pocket = a;
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        var loaded = copy.tasks().get(com.tranquoc.soulfellow.task.TaskTypes.RECOVER);
        helper.assertTrue(loaded != null && loaded.placed.equals(java.util.List.of(a, b)) && b.equals(loaded.placed.get(1))
                && recover.shelterCenter.equals(loaded.shelterCenter) && recover.dugPos.equals(loaded.dugPos),
                "Shelter box blocks, centre and dug hole survive saving");
        var pocket = copy.tasks().get(com.tranquoc.soulfellow.task.TaskTypes.AIR_POCKET);
        helper.assertTrue(pocket != null && a.equals(pocket.pocket), "Air pocket door position survives saving");
        helper.assertTrue(loaded.pauseReason() == com.tranquoc.soulfellow.task.CompanionTask.PauseReason.UNLOADED,
                "A loaded task waits paused");
        copy.tasks().tick(false);
        helper.assertTrue(loaded.isActive(), "Then resumes on the first tick");
        helper.succeed();
    }

    @GameTest
    public void taskPausesWhileDownedAndDropsWhenDone(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        var pocket = c.tasks().getOrCreate(com.tranquoc.soulfellow.task.TaskTypes.AIR_POCKET);
        pocket.pocket = helper.absolutePos(new BlockPos(1, 1, 1));
        c.tasks().tick(true);
        helper.assertTrue(pocket.pauseReason() == com.tranquoc.soulfellow.task.CompanionTask.PauseReason.DOWNED,
                "Downed: tasks pause");
        c.tasks().tick(false);
        helper.assertTrue(pocket.isActive(), "Up again: tasks resume");
        pocket.pocket = null;
        c.tasks().tick(false);
        helper.assertFalse(c.tasks().has(com.tranquoc.soulfellow.task.TaskTypes.AIR_POCKET), "Finished task is dropped");
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(copy.tasks().get(com.tranquoc.soulfellow.task.TaskTypes.AIR_POCKET) == null,
                "Finished task is not saved");
        helper.succeed();
    }

    @GameTest
    public void shelterAndWorkSurviveReload(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos center = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos furnace = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos torch = helper.absolutePos(new BlockPos(1, 2, 1));
        c.startShelter(center, net.minecraft.core.Direction.EAST);
        c.closeShelter();
        c.setStairStep(5);
        c.setWorkFurnace(furnace);
        c.getWorkTorches().add(torch);
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(center.equals(copy.getShelterCenter()) && copy.getShelterDoor() == net.minecraft.core.Direction.EAST
                && copy.isShelterClosed() && copy.getStairStep() == 5, "Shelter, door, closed and stair step survive saving");
        helper.assertTrue(furnace.equals(copy.getWorkFurnace()) && copy.getWorkTorches().contains(torch),
                "Placed furnace and torches to pick up survive saving");
        copy.clearShelter();
        helper.assertTrue(copy.getShelterCenter() == null && !copy.isShelterClosed(), "Clearing the shelter drops it");
        helper.succeed();
    }

    @GameTest
    public void oldShelterSaveIsMigrated(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        CompoundTag tag = save(helper, c);
        BlockPos center = helper.absolutePos(new BlockPos(2, 1, 2));
        tag.putIntArray("ShelterCenter", new int[] {center.getX(), center.getY(), center.getZ()});
        tag.putString("ShelterDoor", "south");
        tag.putBoolean("ShelterClosed", true);
        tag.putIntArray("WorkFurnace", new int[] {center.getX(), center.getY(), center.getZ() + 1});
        SoulfellowEntity copy = loadCopy(helper, tag);
        helper.assertTrue(center.equals(copy.getShelterCenter()) && copy.isShelterClosed()
                && copy.getShelterDoor() == net.minecraft.core.Direction.SOUTH, "0.2.x shelter keys become a shelter task");
        helper.assertTrue(center.south().equals(copy.getWorkFurnace()), "0.2.x furnace key becomes a work task");
        helper.succeed();
    }

    // ---------- Beta 1: rơi an toàn, Xô nước ----------

    @GameTest
    public void fallSafetyKnowsSoftLandings(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        helper.setBlock(1, 1, 0, Blocks.HAY_BLOCK);
        helper.setBlock(2, 1, 0, Blocks.WATER);
        helper.setBlock(3, 4, 0, Blocks.COBWEB);
        helper.setBlock(0, 1, 3, Blocks.SLIME_BLOCK);
        helper.setBlock(1, 1, 3, Blocks.LAVA);
        var level = helper.getLevel();
        java.util.function.IntBinaryOperator damage = (x, z) -> com.tranquoc.soulfellow.ai.FallSafety
                .predict(c, level, helper.absolutePos(new BlockPos(x, 7, z)), 0.0).damage();
        helper.assertValueEqual(damage.applyAsInt(0, 0), 3, "6 blocks onto stone: 3 damage");
        helper.assertValueEqual(damage.applyAsInt(1, 0), 0, "Hay bale cuts fall damage to 20%");
        helper.assertValueEqual(damage.applyAsInt(2, 0), 0, "Water: no fall damage");
        helper.assertValueEqual(damage.applyAsInt(3, 0), 0, "Cobweb resets the fall, 3 blocks left");
        helper.assertValueEqual(damage.applyAsInt(0, 3), 0, "Slime block: no fall damage");
        helper.assertTrue(com.tranquoc.soulfellow.ai.FallSafety.predict(c, level, helper.absolutePos(new BlockPos(1, 7, 3)), 0.0)
                .harmful(), "Never land in lava");
        helper.succeed();
    }

    @GameTest
    public void pathJumpsDownIntoWater(GameTestHelper helper) {
        floor(helper);
        for (int x = 0; x < 4; x++) {
            for (int z = 1; z < 4; z++) {
                helper.setBlock(x, 1, z, Blocks.WATER);
            }
        }
        helper.setBlock(1, 5, 0, Blocks.STONE);
        // Tìm đường chỉ chạy khi com đứng trên đất (GroundPathNavigation.canUpdatePath): chờ com đáp xuống cột đá.
        SoulfellowEntity c = helper.spawn(ModEntities.SOULFELLOW, 1, 6, 0);
        BlockPos pool = helper.absolutePos(new BlockPos(2, 1, 3));
        helper.succeedWhen(() -> {
            helper.assertTrue(c.onGround() || c.isInWater(), "Standing");
            var path = c.getNavigation().createPath(pool, 0);
            helper.assertTrue(path != null && path.canReach(), "A 5-block drop into water is a safe way down");
        });
    }

    @GameTest
    public void bucketsAndCushionsAreKept(GameTestHelper helper) {
        helper.assertTrue(ItemKnowledge.role(new ItemStack(Items.WATER_BUCKET)) == ItemKnowledge.Role.TOOL
                && ItemKnowledge.role(new ItemStack(Items.BUCKET)) == ItemKnowledge.Role.TOOL
                && ItemKnowledge.role(new ItemStack(Items.SLIME_BLOCK)) == ItemKnowledge.Role.TOOL,
                "Buckets and fall cushions are kept and picked up");
        helper.assertTrue(ItemKnowledge.role(new ItemStack(Items.LAVA_BUCKET)) == ItemKnowledge.Role.DANGEROUS,
                "Lava bucket is still never used");
        helper.succeed();
    }

    @GameTest
    public void prefersFeatherFallingBoots(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        ItemStack feather = new ItemStack(Items.IRON_BOOTS);
        feather.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.FEATHER_FALLING), 2);
        c.getBag().addItem(feather);
        c.autoEquip(false);
        helper.assertTrue(RangedCombat.enchantLevel(helper.getLevel(), c.getItemBySlot(EquipmentSlot.FEET),
                Enchantments.FEATHER_FALLING) == 2, "Wears the Feather Falling boots");
        helper.succeed();
    }

    // ---------- Beta 1: Vật tổ, Khiên ----------

    @GameTest
    public void totemSavesFromLethalHit(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        c.getBag().addItem(new ItemStack(Items.TOTEM_OF_UNDYING));
        c.setHealth(4.0F);
        c.getTotemControl().tick(helper.getLevel());
        helper.assertTrue(c.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "Low health: totem goes to the off hand");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(c.getBag(), s -> s.is(Items.SHIELD)) == 1,
                "Shield is put in the bag");
        c.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 50.0F);
        helper.assertTrue(c.isAlive() && !c.isDowned() && !c.getOffhandItem().is(Items.TOTEM_OF_UNDYING),
                "Totem used up like a player's: alive, not downed");
        helper.succeed();
    }

    @GameTest
    public void remakesBrokenShield(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        c.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        c.getBag().addItem(new ItemStack(Items.IRON_INGOT));
        c.getBag().addItem(new ItemStack(Items.OAK_PLANKS, 6));
        ItemStack made = com.tranquoc.soulfellow.entity.CompanionProgression.craftShieldIfMissing(c, helper.getLevel());
        helper.assertTrue(made.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS), "Makes a new shield from 1 iron and 6 planks");
        helper.succeed();
    }

    @GameTest
    public void teamworkRaisesAffinityWithDailyCap(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.setAffinity(0);
        for (int i = 0; i < 40; i++) {
            c.gainTeamwork(1.0F);
        }
        int cap = com.tranquoc.soulfellow.config.SoulfellowConfig.get().bond.dailyCapTeamwork;
        helper.assertTrue(c.getAffinity() > 0 && c.getAffinity() <= cap,
                "Doing things together raises affinity, up to the daily cap (" + c.getAffinity() + ")");
        helper.succeed();
    }

    // ---------- Beta 1: căn cứ ----------

    @GameTest
    public void homeIntentsAndSaving(GameTestHelper helper) {
        java.util.function.Function<String, com.tranquoc.soulfellow.command.ChatCommands.Intent> p =
                t -> com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(t));
        helper.assertTrue(p.apply("đây là nhà") == com.tranquoc.soulfellow.command.ChatCommands.Intent.HOME_SET, "đây là nhà");
        helper.assertTrue(p.apply("làm nhà ở đây") == com.tranquoc.soulfellow.command.ChatCommands.Intent.HOME_SET,
                "làm nhà ở đây is not STAY");
        helper.assertTrue(p.apply("không phải nhà") == com.tranquoc.soulfellow.command.ChatCommands.Intent.HOME_CANCEL,
                "không phải nhà");
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos bed = helper.absolutePos(new BlockPos(2, 1, 2));
        net.minecraft.core.GlobalPos home = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), bed);
        c.setHome(home);
        c.setHomeBed(bed.east());
        helper.assertTrue(c.isAtHome(), "Standing next to the home bed is at home");
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(home.equals(copy.getHome()) && bed.east().equals(copy.getHomeBed()), "Home and own bed survive saving");
        helper.succeed();
    }

    @GameTest
    public void craftsWoolBed(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        // Tên hằng số Len theo màu khác nhau giữa các bản: lấy Len trắng theo id.
        net.minecraft.world.item.Item wool = BuiltInRegistries.ITEM.getValue(
                net.minecraft.resources.Identifier.withDefaultNamespace("white_wool"));
        c.getBag().addItem(new ItemStack(wool, 3));
        c.getBag().addItem(new ItemStack(Items.OAK_PLANKS, 3));
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionHome.craftWoolBed(c, helper.getLevel()), "Makes a wool bed");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(c.getBag(), s -> !s.isEmpty()
                && net.minecraft.world.level.block.Block.byItem(s.getItem()) instanceof net.minecraft.world.level.block.BedBlock) == 1,
                "A wool bed in the bag");
        helper.succeed();
    }

    @GameTest
    public void storeLabelsAndSorting(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.labelCategory("Quặng")
                == com.tranquoc.soulfellow.ai.CompanionStoreGoal.Category.ORE, "Quặng sign = ores");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.labelCategory("Đồ ăn")
                == com.tranquoc.soulfellow.ai.CompanionStoreGoal.Category.FOOD, "Đồ ăn sign = food");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.labelCategory("Rương của Quốc") == null,
                "Other text is not a label");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.category(new ItemStack(Items.RAW_IRON))
                == com.tranquoc.soulfellow.ai.CompanionStoreGoal.Category.ORE, "Raw iron goes with ores");
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionStoreGoal.storable(c, new ItemStack(Items.IRON_SWORD)),
                "Weapons are kept");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.storable(c, new ItemStack(Items.BONE)),
                "Mob loot is stored");
        helper.succeed();
    }

    @GameTest
    public void professionsByJobBlock(GameTestHelper helper) {
        java.util.function.Function<String, com.tranquoc.soulfellow.command.ChatCommands.Intent> p =
                t -> com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(t));
        helper.assertTrue(p.apply("làm đầu bếp") == com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_COOK, "đầu bếp");
        helper.assertTrue(p.apply("làm thợ làm tên") == com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_FLETCHER, "thợ làm tên");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProfession.forBlock(Blocks.SMOKER.defaultBlockState())
                == com.tranquoc.soulfellow.entity.CompanionProfession.COOK, "Smoker = Cook");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProfession.forBlock(Blocks.COMPOSTER.defaultBlockState())
                == com.tranquoc.soulfellow.entity.CompanionProfession.FARMER, "Composter = Farmer");
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos site = helper.absolutePos(new BlockPos(3, 1, 3));
        c.setProfession(com.tranquoc.soulfellow.entity.CompanionProfession.ARMORER, true);
        c.setJobSite(site);
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(copy.getProfession() == com.tranquoc.soulfellow.entity.CompanionProfession.ARMORER
                && copy.isProfessionManual() && site.equals(copy.getJobSite()), "Profession and job site survive saving");
        helper.succeed();
    }

    @GameTest
    public void ownerStashMergesAndSaves(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.stashOwnerItem(new ItemStack(Items.DIAMOND, 10));
        c.stashOwnerItem(new ItemStack(Items.DIAMOND, 5));
        c.stashOwnerItem(new ItemStack(Items.IRON_SWORD));
        helper.assertTrue(c.getOwnerStash().size() == 2 && c.getOwnerStash().get(0).getCount() == 15,
                "Owner's dropped items are kept together");
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(copy.getOwnerStash().size() == 2, "Kept items survive saving");
        helper.succeed();
    }

    // ---------- Beta 1: tìm đường mới, Bàn làm tên ----------

    @GameTest
    public void gapJumpReachMatchesPlayer(GameTestHelper helper) {
        com.tranquoc.soulfellow.ai.GapJump.Geometry open = new com.tranquoc.soulfellow.ai.GapJump.Geometry(2, 3, 99.0);
        var one = com.tranquoc.soulfellow.ai.GapJump.plan(1, 0, open, true, 0.1);
        helper.assertTrue(one != null && one.stand(), "A 1-block gap is a standing jump from the edge");
        var three = com.tranquoc.soulfellow.ai.GapJump.plan(3, 0, open, true, 0.1);
        helper.assertTrue(three != null && three.sprint(), "A 3-block gap needs a sprint jump");
        helper.assertTrue(com.tranquoc.soulfellow.ai.GapJump.plan(3, 0, open, false, 0.1) == null,
                "Too hungry to sprint: no 3-block gap");
        helper.assertTrue(com.tranquoc.soulfellow.ai.GapJump.plan(2, 1, open, true, 0.1) != null,
                "Sprint jump up one block over a 2-block gap");
        helper.assertTrue(com.tranquoc.soulfellow.ai.GapJump.plan(3, 1, new com.tranquoc.soulfellow.ai.GapJump.Geometry(0, 1, 99.0), true, 0.1) == null,
                "No run-up: can't jump up over a 3-block gap");
        helper.succeed();
    }

    @GameTest(maxTicks = 60)
    public void pathJumpsAcrossGap(GameTestHelper helper) {
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 3; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
                if (x < 2 || x > 3) {
                    helper.setBlock(x, 1, z, Blocks.STONE);
                    helper.setBlock(x, 2, z, Blocks.STONE);
                }
            }
        }
        SoulfellowEntity c = helper.spawn(ModEntities.SOULFELLOW, 0, 3, 1);
        BlockPos target = helper.absolutePos(new BlockPos(5, 3, 1));
        helper.succeedWhen(() -> {
            helper.assertTrue(c.onGround(), "Standing");
            var path = c.getNavigation().createPath(target, 0);
            helper.assertTrue(path != null && path.canReach(), "Jumps a 2-block gap it can't climb out of");
        });
    }

    @GameTest(maxTicks = 60)
    public void pathCrawlsThroughLowGap(GameTestHelper helper) {
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 5; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        for (int i = 1; i <= 3; i++) {
            for (int y = 1; y <= 2; y++) {
                helper.setBlock(1, y, i, Blocks.STONE);
                helper.setBlock(3, y, i, Blocks.STONE);
                helper.setBlock(i, y, 1, Blocks.STONE);
                helper.setBlock(i, y, 3, Blocks.STONE);
            }
        }
        helper.setBlock(3, 1, 2, Blocks.AIR); // khe cao 1 khối
        SoulfellowEntity c = helper.spawn(ModEntities.SOULFELLOW, 2, 1, 2);
        BlockPos target = helper.absolutePos(new BlockPos(5, 1, 2));
        helper.succeedWhen(() -> {
            helper.assertTrue(c.onGround(), "Standing");
            var path = c.getNavigation().createPath(target, 0);
            helper.assertTrue(path != null && path.canReach(), "Crawls out through the 1-block gap");
        });
    }

    @GameTest
    public void crawlPoseIsPlayerSized(GameTestHelper helper) {
        floor(helper);
        SoulfellowEntity c = helper.spawn(ModEntities.SOULFELLOW, 1, 1, 1);
        c.setPose(net.minecraft.world.entity.Pose.SWIMMING);
        helper.assertTrue(Math.abs(c.getBbHeight() - 0.6F) < 1.0E-4 && c.isVisuallyCrawling(), "Crawling is 0.6 tall like a player");
        helper.succeed();
    }

    @GameTest
    public void fletchingTableMakesArrows(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        com.tranquoc.soulfellow.menu.FletchingMenu menu = new com.tranquoc.soulfellow.menu.FletchingMenu(1, player.getInventory());
        menu.inputs.setItem(0, new ItemStack(Items.FLINT, 2));
        menu.inputs.setItem(1, new ItemStack(Items.STICK, 2));
        menu.inputs.setItem(2, new ItemStack(Items.FEATHER, 2));
        ItemStack out = menu.getSlot(com.tranquoc.soulfellow.menu.FletchingMenu.RESULT_SLOT).getItem();
        helper.assertTrue(out.is(Items.ARROW) && out.getCount() == 8, "Flint + Stick + Feather = 8 Arrows");
        menu.inputs.setItem(0, new ItemStack(Items.GLOWSTONE_DUST, 4));
        menu.inputs.setItem(1, new ItemStack(Items.ARROW));
        menu.inputs.setItem(2, ItemStack.EMPTY);
        out = menu.getSlot(com.tranquoc.soulfellow.menu.FletchingMenu.RESULT_SLOT).getItem();
        helper.assertTrue(out.is(Items.SPECTRAL_ARROW) && out.getCount() == 2, "4 Glowstone Dust + Arrow = 2 Spectral Arrows");
        helper.succeed();
    }

    // ---------- Beta 1: khu vực ghi nhớ ----------

    @GameTest
    public void areaChatIsUnderstood(GameTestHelper helper) {
        helper.assertTrue("Mỏ sắt".equals(com.tranquoc.soulfellow.command.ChatCommands.markName("Alex khu vực này là Mỏ sắt!")),
                "Area name keeps what the owner typed");
        helper.assertTrue("Mỏ sắt".equals(com.tranquoc.soulfellow.command.ChatCommands.leadName("com dẫn đường tới khu Mỏ sắt")),
                "Lead to a named area");
        helper.assertTrue("mo sat".equals(com.tranquoc.soulfellow.command.ChatCommands.leadName("com dan toi mo sat")),
                "Lead without diacritics");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.isAreaCommand("com có những khu nào",
                com.tranquoc.soulfellow.command.ChatCommands.normalize("com có những khu nào")), "List areas");
        helper.assertTrue(!com.tranquoc.soulfellow.command.ChatCommands.isAreaCommand("com đi theo mình",
                com.tranquoc.soulfellow.command.ChatCommands.normalize("com đi theo mình")), "Follow is not an area command");
        for (String line : com.tranquoc.soulfellow.ai.CompanionAreaGoal.signLines("Mỏ sắt phía bắc của chúng ta")) {
            helper.assertTrue(line.length() <= 15, "Sign lines fit: " + line);
        }
        helper.succeed();
    }

    @GameTest
    public void areasAreRememberedPerOwner(GameTestHelper helper) {
        com.tranquoc.soulfellow.registry.CompanionAreas areas = new com.tranquoc.soulfellow.registry.CompanionAreas();
        UUID owner = UUID.randomUUID();
        net.minecraft.core.GlobalPos here = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new BlockPos(100, 64, 100));
        areas.put(owner, new com.tranquoc.soulfellow.registry.CompanionAreas.Area("Mỏ sắt", here, java.util.Optional.empty()));
        net.minecraft.core.GlobalPos close = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new BlockPos(110, 64, 100));
        helper.assertTrue(areas.near(owner, close, 16) != null, "A spot 10 blocks away is inside the area");
        helper.assertTrue(areas.find(owner, "mo sat") != null, "Found without diacritics");
        helper.assertTrue(areas.find(UUID.randomUUID(), "mo sat") == null, "Other players don't share areas");
        helper.succeed();
    }

    @GameTest
    public void companionConversationQueriesAreRecognized(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("thời tiết thế nào")) == com.tranquoc.soulfellow.command.ChatCommands.Intent.WEATHER_QUERY, "Weather question");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("mùa này trồng cây gì")) == com.tranquoc.soulfellow.command.ChatCommands.Intent.ADDON_TOPIC, "Seasonal crop question (Soulfellow Extras)");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("đang làm gì")) == com.tranquoc.soulfellow.command.ChatCommands.Intent.WORK_QUERY, "Work status question");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("tình trạng của bạn")) == com.tranquoc.soulfellow.command.ChatCommands.Intent.STATUS_QUERY, "Companion status question");
        helper.succeed();
    }

    // ---------- Beta 1: dưới nước nâng cao ----------

    @GameTest
    public void monumentChatAsksForAxolotls(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(
                com.tranquoc.soulfellow.command.ChatCommands.normalize("đi Đền đại dương thôi"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.MONUMENT, "Ocean Monument trip");
        helper.succeed();
    }

    @GameTest
    public void miningFatigueStopsDigging(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos stone = helper.absolutePos(new BlockPos(1, 0, 1));
        c.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MINING_FATIGUE, 6000, 2));
        helper.assertTrue(!com.tranquoc.soulfellow.ai.BlockBreaking.mayBreak(c, helper.getLevel(), stone,
                helper.getLevel().getBlockState(stone)), "Elder Guardian's Mining Fatigue: fight, don't dig");
        helper.succeed();
    }

    @GameTest
    public void turtleShellOnlyCountsUnderwater(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        helper.assertTrue(c.getUnderwaterGear().waterBonus(new ItemStack(Items.TURTLE_HELMET), EquipmentSlot.HEAD) == 0.0,
                "On land the Turtle Shell is just a weak helmet");
        helper.succeed();
    }

    // ---------- Beta 1: tự chế đồ ----------

    @GameTest
    public void craftsIronToolsKeepingShieldIron(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.getBag().addItem(new ItemStack(Items.IRON_INGOT, 5));
        c.getBag().addItem(new ItemStack(Items.STICK, 4));
        c.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        ItemStack made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(c, helper.getLevel());
        helper.assertTrue(made.isEmpty(), "5 Iron is not enough: 4 are kept for Shield and Bucket");
        c.getBag().addItem(new ItemStack(Items.IRON_INGOT, 2));
        made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(c, helper.getLevel());
        helper.assertTrue(made.is(Items.IRON_PICKAXE), "Iron Pickaxe first, got " + made);
        helper.succeed();
    }

    @GameTest
    public void strippedLogNames(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.ai.LogStripper.strippedOf(Blocks.OAK_LOG) == Blocks.STRIPPED_OAK_LOG, "Oak Log");
        helper.assertTrue(com.tranquoc.soulfellow.ai.LogStripper.strippedOf(Blocks.CRIMSON_STEM) == Blocks.STRIPPED_CRIMSON_STEM, "Crimson Stem");
        helper.assertTrue(com.tranquoc.soulfellow.ai.LogStripper.strippedOf(Blocks.STONE) == null, "Stone can't be stripped");
        helper.succeed();
    }

    @GameTest
    public void makesCopperBootsNotMoreLeggings(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.COPPER_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.COPPER_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.COPPER_LEGGINGS));
        c.getBag().addItem(new ItemStack(Items.COPPER_PICKAXE));
        c.getBag().addItem(new ItemStack(Items.COPPER_AXE));
        c.getBag().addItem(new ItemStack(Items.COPPER_SWORD));
        c.getBag().addItem(new ItemStack(Items.COPPER_INGOT, 20));
        c.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        ItemStack made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(c, helper.getLevel());
        helper.assertTrue(made.is(Items.COPPER_BOOTS), "Missing boots are made, got " + made);
        made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(c, helper.getLevel());
        helper.assertTrue(!made.is(Items.COPPER_LEGGINGS) && !made.is(Items.COPPER_BOOTS), "No duplicate armor, got " + made);
        helper.succeed();
    }

    @GameTest
    public void shearsOnlyWhenNeededAfterIronTools(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        c.getBag().addItem(new ItemStack(Items.BUCKET));
        c.getBag().addItem(new ItemStack(Items.IRON_INGOT, 2));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.craftShearsIfNeeded(c, helper.getLevel()).isEmpty(),
                "Iron goes to the Iron Pickaxe, Sword and Axe first");
        c.getBag().addItem(new ItemStack(Items.IRON_PICKAXE));
        c.getBag().addItem(new ItemStack(Items.IRON_SWORD));
        c.getBag().addItem(new ItemStack(Items.IRON_AXE));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.craftShearsIfNeeded(c, helper.getLevel()).is(Items.SHEARS),
                "Spare Iron: Shears when wool is needed");
        helper.succeed();
    }

    @GameTest
    public void usesTheRightTool(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COPPER_SWORD));
        c.getBag().addItem(new ItemStack(Items.STONE_AXE));
        c.getBag().addItem(new ItemStack(Items.STONE_PICKAXE));
        c.getBag().addItem(new ItemStack(Items.SHEARS));
        com.tranquoc.soulfellow.ai.BlockBreaking.equipFor(c, Blocks.OAK_LOG.defaultBlockState());
        helper.assertTrue(c.getMainHandItem().is(Items.STONE_AXE), "Axe for logs");
        com.tranquoc.soulfellow.ai.BlockBreaking.equipFor(c, Blocks.STONE.defaultBlockState());
        helper.assertTrue(c.getMainHandItem().is(Items.STONE_PICKAXE), "Pickaxe for stone");
        com.tranquoc.soulfellow.ai.BlockBreaking.equipFor(c, Blocks.OAK_LEAVES.defaultBlockState());
        helper.assertTrue(c.getMainHandItem().is(Items.SHEARS), "Shears for leaves");
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COPPER_SWORD));
        c.getBag().addItem(new ItemStack(Items.STONE_PICKAXE));
        com.tranquoc.soulfellow.ai.BlockBreaking.equipFor(c, Blocks.OAK_LEAVES.defaultBlockState());
        helper.assertTrue(c.getMainHandItem().isEmpty() || !c.getMainHandItem().is(Items.COPPER_SWORD),
                "No sword for leaves, got " + c.getMainHandItem());
        helper.succeed();
    }

    @GameTest
    public void grassIsCutWithKnife(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.isKnifeBlock(Blocks.SHORT_GRASS.defaultBlockState()), "Short grass is a knife block");
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.isKnifeBlock(Blocks.TALL_GRASS.defaultBlockState()), "Tall grass is a knife block");
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.isKnifeBlock(Blocks.WHEAT.defaultBlockState()), "Wheat is a knife block");
        helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.isKnifeBlock(Blocks.STONE.defaultBlockState()), "Stone is not");
        helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.isKnife(new ItemStack(Items.IRON_SWORD)), "A sword is not a knife");
        helper.succeed();
    }

    @GameTest
    public void wildCropsAndCabinetsAreRecognized(GameTestHelper helper) {
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionForageGoal.isWildCrop(Blocks.SHORT_GRASS.defaultBlockState()), "Grass is not a wild crop");
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionForageGoal.isWildCrop(Blocks.WHEAT.defaultBlockState()), "Wheat is not a wild crop");
        BlockPos chest = new BlockPos(1, 1, 1);
        helper.setBlock(chest, Blocks.CHEST);
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.isStorage(helper.getLevel().getBlockEntity(helper.absolutePos(chest))), "Chest is storage");
        BlockPos furnace = new BlockPos(2, 1, 1);
        helper.setBlock(furnace, Blocks.FURNACE);
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionStoreGoal.isStorage(helper.getLevel().getBlockEntity(helper.absolutePos(furnace))), "Furnace is not storage");
        helper.succeed();
    }

    @GameTest
    public void tillChatAndHoe(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("cuốc đất ở đây"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.TILL, "Till");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("làm ruộng đi"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.TILL, "Make a field");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("làm đất màu mỡ"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.TILL_RICH, "Rich soil");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("làm nông dân"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_FARMER, "Farmer job");
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        c.getBag().addItem(new ItemStack(Items.COBBLESTONE, 2));
        c.getBag().addItem(new ItemStack(Items.STICK, 2));
        c.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        ItemStack hoe = com.tranquoc.soulfellow.entity.CompanionProgression.craftHoeIfMissing(c, helper.getLevel());
        helper.assertTrue(hoe.is(Items.STONE_HOE), "Stone Hoe, got " + hoe);
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.craftHoeIfMissing(c, helper.getLevel()).isEmpty(),
                "Only one Hoe");
        helper.succeed();
    }

    @GameTest
    public void handbookListsCommands(GameTestHelper helper) {
        for (com.tranquoc.soulfellow.item.Handbook.Book b : com.tranquoc.soulfellow.item.Handbook.Book.values()) {
            ItemStack book = com.tranquoc.soulfellow.item.Handbook.create(b);
            helper.assertTrue(book.is(Items.WRITTEN_BOOK), "Handbook is a written book");
            var content = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
            helper.assertTrue(content != null && content.pages().size() == b.pageCount(), b + ": all pages");
            helper.assertTrue(b.firstPage(b.sections().get(0)) == 2, b + ": cover, then section 1");
            helper.assertTrue(helper.getLevel().getServer().getAdvancements().get(Soulfellow.id(b.advancement())) != null,
                    b + ": once-only advancement exists");
        }
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("sổ tay"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.HANDBOOK, "Ask for the handbook");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("làm ruộng ở đây"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.TILL, "Field here is not Stay");
        for (String lang : new String[]{"vi_vn", "en_us"}) {
            com.google.gson.JsonObject json = readLang(lang);
            for (String key : com.tranquoc.soulfellow.item.Handbook.langKeys()) {
                helper.assertTrue(json.has(key), lang + " missing " + key);
            }
        }
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("sổ tay"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.HANDBOOK, "Ask for the handbook");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("làm ruộng ở đây"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.TILL, "Field here is not Stay");
        helper.succeed();
    }

    @GameTest
    public void cropAlmanacListsCrops(GameTestHelper helper) {
        var entries = com.tranquoc.soulfellow.item.CropAlmanac.entries();
        java.util.Set<String> ids = new java.util.HashSet<>();
        entries.forEach(e -> ids.add(e.id().toString()));
        for (String id : new String[]{"minecraft:wheat", "minecraft:carrots", "minecraft:pumpkin_stem", "minecraft:nether_wart",
                "minecraft:sugar_cane", "minecraft:sweet_berry_bush"}) {
            helper.assertTrue(ids.contains(id), "Almanac lists " + id);
        }
        helper.assertFalse(ids.contains("minecraft:oak_sapling"), "No saplings");
        helper.assertTrue(entries.get(0).id().getNamespace().equals("minecraft"), "Minecraft crops first");
        ItemStack book = com.tranquoc.soulfellow.item.CropAlmanac.create(null);
        var content = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
        helper.assertTrue(content != null && content.pages().size() <= 100 && content.pages().size() > 3, "Cover, intro, checklist, crop pages within 100");
        helper.assertTrue(helper.getLevel().getServer().getAdvancements().get(Soulfellow.id(com.tranquoc.soulfellow.item.CropAlmanac.ADVANCEMENT)) != null,
                "Once-only almanac advancement exists");
        for (String lang : new String[]{"vi_vn", "en_us"}) {
            com.google.gson.JsonObject json = readLang(lang);
            for (String key : com.tranquoc.soulfellow.item.CropAlmanac.langKeys()) {
                helper.assertTrue(json.has(key), lang + " missing " + key);
            }
        }
        helper.succeed();
    }

    @GameTest
    public void farmerPicksRipeFruit(GameTestHelper helper) {
        var bush = net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH.defaultBlockState();
        var age = net.minecraft.world.level.block.SweetBerryBushBlock.AGE;
        helper.assertTrue(com.tranquoc.soulfellow.ai.FruitPicking.ripe(bush.setValue(age, 3)), "Ripe berry bush is picked");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FruitPicking.ripe(bush.setValue(age, 2)), "Unripe berry bush is left");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FruitPicking.ripe(net.minecraft.world.level.block.Blocks.WHEAT.defaultBlockState()
                .setValue(net.minecraft.world.level.block.CropBlock.AGE, 7)), "Crops are harvested, not picked");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FruitPicking.ripe(net.minecraft.world.level.block.Blocks.SUGAR_CANE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.SugarCaneBlock.AGE, 15)), "Sugar cane is not picked");
        helper.assertTrue(com.tranquoc.soulfellow.ai.FruitPicking.ripe(net.minecraft.world.level.block.Blocks.CAVE_VINES.defaultBlockState()
                .setValue(net.minecraft.world.level.block.CaveVines.BERRIES, true)), "Glow berries are picked");
        helper.succeed();
    }

    @GameTest
    public void vanillaCombatWithoutBetterCombat(GameTestHelper helper) {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("bettercombat")) {
            helper.succeed();
            return;
        }
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        helper.assertFalse(com.tranquoc.soulfellow.compat.BetterCombatCompat.isWeapon(sword), "No Better Combat: vanilla sword");
        helper.assertTrue(com.tranquoc.soulfellow.compat.BetterCombatCompat.rangeBonus(sword) == 0.0, "No range bonus");
        helper.assertFalse(com.tranquoc.soulfellow.compat.BetterCombatCompat.isTwoHanded(sword), "Not two-handed");
        helper.succeed();
    }

    @GameTest
    public void cookJobBlocks(GameTestHelper helper) {
        var cook = com.tranquoc.soulfellow.entity.CompanionProfession.COOK;
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProfession.forBlock(Blocks.SMOKER.defaultBlockState()) == cook,
                "Smoker makes a Cook");
        helper.assertFalse(com.tranquoc.soulfellow.entity.CompanionProfession.isKitchenStove(Blocks.SMOKER.defaultBlockState()),
                "A Smoker is not a kitchen Stove");
        helper.assertFalse(cook.isJobBlock(Blocks.FURNACE.defaultBlockState()), "A Furnace is not a Cook's job block");
        helper.succeed();
    }

    // 26.3 không còn hằng số Items cho đồ theo màu (Thuốc nhuộm, Nến màu...): tìm theo id.
    private static net.minecraft.world.item.Item itemById(String path) {
        for (net.minecraft.world.item.Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath().equals(path)) {
                return item;
            }
        }
        return Items.AIR;
    }

    @GameTest
    public void beekeeperBasics(GameTestHelper helper) {
        var bee = com.tranquoc.soulfellow.entity.CompanionProfession.BEEKEEPER;
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProfession.forBlock(Blocks.BEEHIVE.defaultBlockState()) == bee, "Beehive");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProfession.forBlock(Blocks.BEE_NEST.defaultBlockState()) == bee, "Bee Nest");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize("nuôi ong đi"))
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_BEEKEEPER, "Beekeeper chat");
        helper.assertFalse(com.tranquoc.soulfellow.ai.BeekeeperWork.isFull(Blocks.BEEHIVE.defaultBlockState()), "New hive is empty");
        // Khói: Lửa trại cháy cách dưới tổ 2 khối, giữa là không khí.
        BlockPos hive = new BlockPos(1, 4, 1);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.CAMPFIRE);
        helper.setBlock(hive, Blocks.BEEHIVE);
        helper.assertTrue(com.tranquoc.soulfellow.ai.BeekeeperWork.smoked(helper.getLevel(), helper.absolutePos(hive)), "Smoked hive");
        helper.setBlock(new BlockPos(1, 3, 1), Blocks.STONE);
        helper.assertFalse(com.tranquoc.soulfellow.ai.BeekeeperWork.smoked(helper.getLevel(), helper.absolutePos(hive)), "Smoke blocked");
        // Nến: Chỉ + Sáp ong; có Thuốc nhuộm thì nhuộm.
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.getBag().addItem(new ItemStack(Items.STRING, 2));
        c.getBag().addItem(new ItemStack(Items.HONEYCOMB, 2));
        c.getBag().addItem(new ItemStack(itemById("red_dye"), 1));
        com.tranquoc.soulfellow.ai.BeekeeperWork.makeCandles(c, helper.getLevel());
        net.minecraft.world.item.Item redCandle = itemById("red_candle");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(c.getBag(), s -> s.is(redCandle)) == 1, "One red candle");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(c.getBag(), s -> s.is(Items.CANDLE)) == 1, "One plain candle");
        helper.succeed();
    }


    // ---------- Soulfellow agricultural seasons ----------

    @GameTest
    public void seasonCalendarRotatesEveryTwentyFourDays(GameTestHelper helper) {
        helper.assertTrue(SeasonManager.seasonForDay(0) == Season.SPRING, "Day 0 should be spring");
        helper.assertTrue(SeasonManager.seasonForDay(23) == Season.SPRING, "Day 23 should be spring");
        helper.assertTrue(SeasonManager.seasonForDay(24) == Season.SUMMER, "Day 24 should be summer");
        helper.assertTrue(SeasonManager.seasonForDay(48) == Season.AUTUMN, "Day 48 should be autumn");
        helper.assertTrue(SeasonManager.seasonForDay(72) == Season.WINTER, "Day 72 should be winter");
        helper.assertTrue(SeasonManager.seasonForDay(96) == Season.SPRING, "Day 96 should start a new year");
        helper.assertTrue(SeasonManager.seasonForDay(-1) == Season.WINTER, "Negative day should wrap safely");
        helper.succeed();
    }

    @GameTest
    public void cropSeasonTagsControlPlantingEligibility(GameTestHelper helper) {
        helper.assertTrue(CropSeasonRegistry.isInSeason(Blocks.CARROTS.defaultBlockState(), Season.SPRING),
                "Carrots should be in season in spring");
        helper.assertFalse(CropSeasonRegistry.isInSeason(Blocks.CARROTS.defaultBlockState(), Season.SUMMER),
                "Carrots should be out of season in summer");
        for (Season season : Season.values()) {
            helper.assertTrue(CropSeasonRegistry.isInSeason(Blocks.WHEAT.defaultBlockState(), season),
                    "Wheat should be year-round");
        }
        helper.succeed();
    }

    // ---------- Sổ ruộng ----------

    @GameTest
    public void farmPlotFootprint(GameTestHelper helper) {
        BlockPos c = new BlockPos(100, 64, 100);
        helper.assertTrue(com.tranquoc.soulfellow.ai.FarmPlots.contains(c, c.offset(4, 0, 4)), "Central field corner is inside");
        helper.assertTrue(com.tranquoc.soulfellow.ai.FarmPlots.contains(c, c.offset(-8, 1, 0)), "Pumpkin water row is inside");
        helper.assertTrue(com.tranquoc.soulfellow.ai.FarmPlots.contains(c, c.offset(1, 0, 5)), "Path beside the field is inside");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmPlots.contains(c, c.offset(10, 0, 0)), "Past the water row is outside");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmPlots.contains(c, c.offset(0, 0, 6)), "Past the path is outside");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmPlots.contains(c, c.offset(0, 5, 0)), "Another floor is outside");
        helper.assertTrue(com.tranquoc.soulfellow.ai.FarmPlots.overlaps(c, c.offset(12, 0, 0)), "A field 12 blocks east would overlap");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmPlots.overlaps(c, c.offset(19, 0, 0)), "A field 19 blocks east is clear");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmPlots.overlaps(c, c.offset(0, 0, 11)), "A field 11 blocks south is clear");
        helper.succeed();
    }

    @GameTest
    public void farmPlotSurvivesReloadAndIsFound(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos center = helper.absolutePos(new BlockPos(2, 0, 2));
        c.registerFarmPlot(center);
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(copy.getFarmPlots().contains(center), "Farm plot survives saving");

        var near = com.tranquoc.soulfellow.ai.FarmPlots.find(c, helper.getLevel(), center.offset(1, 0, -3));
        helper.assertTrue(near != null && near.center().equals(center)
                && near.source() == com.tranquoc.soulfellow.ai.FarmPlots.Source.REGISTERED,
                "A command from a shifted spot reuses the old centre, got " + near);
        helper.assertTrue(com.tranquoc.soulfellow.ai.FarmPlots.find(c, helper.getLevel(), center.offset(30, 0, 0)) == null,
                "Far away is a new field");

        SoulfellowEntity mate = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 2, 1, 1);
        mate.bindTo(owner);
        var shared = com.tranquoc.soulfellow.ai.FarmPlots.find(mate, helper.getLevel(), center.offset(-2, 0, 0));
        helper.assertTrue(shared != null && shared.center().equals(center)
                && shared.source() == com.tranquoc.soulfellow.ai.FarmPlots.Source.SHARED,
                "Another companion of the same owner finds the field, got " + shared);

        for (int i = 1; i <= com.tranquoc.soulfellow.ai.FarmPlots.MAX_PER_COMPANION; i++) {
            c.registerFarmPlot(center.offset(i * 40, 0, 0));
        }
        helper.assertTrue(c.getFarmPlots().size() == com.tranquoc.soulfellow.ai.FarmPlots.MAX_PER_COMPANION
                && !c.getFarmPlots().contains(center), "Oldest field is forgotten past the limit");
        helper.succeed();
    }

    @GameTest
    public void reservoirIsNotAFieldCentre(GameTestHelper helper) {
        floor(helper);
        for (BlockPos p : java.util.List.of(new BlockPos(1, 1, 1), new BlockPos(2, 1, 1), new BlockPos(1, 1, 2), new BlockPos(2, 1, 2))) {
            helper.setBlock(p, Blocks.WATER);
        }
        helper.setBlock(new BlockPos(5, 0, 5), Blocks.STONE);
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.WATER);
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionTillGoal.isReservoirCell(helper.getLevel(),
                helper.absolutePos(new BlockPos(2, 1, 2))), "2x2 pool is a reservoir");
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionTillGoal.isReservoirCell(helper.getLevel(),
                helper.absolutePos(new BlockPos(5, 1, 5))), "A single centre water is not a reservoir");
        helper.succeed();
    }

    @GameTest
    public void companionNeverTramplesFarmland(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.ai.FarmGuard.shouldCancel(1.2, 65.5, 64.9375), "Jump onto farmland is cancelled");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmGuard.shouldCancel(2.0, 68.0, 64.9375), "A damaging fall still counts");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmGuard.shouldCancel(0.0, 65.0, 64.9375), "Not falling: nothing to do");

        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        helper.setBlock(new BlockPos(1, 0, 1), Blocks.FARMLAND);
        BlockPos soil = helper.absolutePos(new BlockPos(1, 0, 1));
        c.setPos(soil.getX() + 0.5, soil.getY() + 1.6, soil.getZ() + 0.5);
        c.setOnGround(false);
        c.fallDistance = 1.0F;
        com.tranquoc.soulfellow.ai.FarmGuard.preventTrample(c);
        helper.assertTrue(c.fallDistance < 1.0E-6, "Fall distance cleared above farmland, got " + c.fallDistance);

        c.setPos(soil.getX() + 0.5, soil.getY() + 1.6, soil.getZ() + 0.5);
        c.setOnGround(false);
        c.fallDistance = 6.0F;
        com.tranquoc.soulfellow.ai.FarmGuard.preventTrample(c);
        helper.assertTrue(c.fallDistance > 5.0, "A long fall keeps its fall distance");
        helper.succeed();
    }

    @GameTest
    public void farmerPicksUpSeedsAndProduce(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionPickup.isFarmItem(new ItemStack(Items.BEETROOT_SEEDS)), "Beetroot seeds are farm items");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionPickup.isFarmItem(new ItemStack(Items.MELON_SLICE)), "Melon slices are farm items");
        helper.assertFalse(com.tranquoc.soulfellow.entity.CompanionPickup.isFarmItem(new ItemStack(Items.COBBLESTONE)), "Cobblestone is not");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.category(new ItemStack(Items.MELON_SLICE))
                == com.tranquoc.soulfellow.ai.CompanionStoreGoal.Category.FARM, "Melon slices go to the farm chest");
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        helper.assertFalse(c.wantsForWork(new ItemStack(Items.BEETROOT_SEEDS)), "No profession: seeds are not work items");
        c.setProfession(com.tranquoc.soulfellow.entity.CompanionProfession.FARMER, true);
        helper.assertTrue(c.wantsForWork(new ItemStack(Items.BEETROOT_SEEDS)), "Farmer keeps beetroot seeds");
        helper.assertTrue(c.wantsForWork(new ItemStack(Items.PUMPKIN_SEEDS)), "Farmer keeps pumpkin seeds");
        helper.succeed();
    }

    @GameTest
    public void onlyFarmerSowsAfterTilling(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionTillGoal.sowsAfterTill(false, true), "Farmer sows right after tilling");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionTillGoal.sowsAfterTill(true, false), "Plant all seeds sows for anyone");
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionTillGoal.sowsAfterTill(false, false), "Not a Farmer: only tills");
        helper.succeed();
    }

    @GameTest
    public void farmerTakesSeasonalSeedsFromChest(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.getBag().clearContent();
        c.setProfession(com.tranquoc.soulfellow.entity.CompanionProfession.FARMER, true);
        BlockPos bed = helper.absolutePos(new BlockPos(2, 1, 2));
        c.setHome(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), bed));
        c.setHomeBed(bed.east());
        helper.setBlock(new BlockPos(3, 1, 3), Blocks.CHEST);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(new BlockPos(3, 1, 3)));
        chest.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 20));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE, 5));
        chest.setItem(2, new ItemStack(Items.BEETROOT_SEEDS, 20));
        chest.setItem(3, new ItemStack(Items.MELON_SEEDS, 20));
        int taken = com.tranquoc.soulfellow.ai.FarmSeeds.fetchRegularSeeds(c, helper.getLevel(), 10, true);
        helper.assertTrue(taken == 10, "Took exactly the 10 seeds asked for, got " + taken);
        helper.assertTrue(countBag(c, Items.WHEAT_SEEDS) == 5 && countBag(c, Items.BEETROOT_SEEDS) == 5,
                "Seeds are split evenly for intercropping");
        helper.assertTrue(countBag(c, Items.MELON_SEEDS) == 0, "Melon seeds are not used for the middle field");
        helper.assertTrue(chest.getItem(1).is(Items.COBBLESTONE), "Other items stay in the chest");
        int gourd = com.tranquoc.soulfellow.ai.FarmSeeds.fetchGourdSeeds(c, helper.getLevel(), true, 0, 4);
        helper.assertTrue(gourd == 4 && countBag(c, Items.MELON_SEEDS) == 4, "Only the 4 empty stem tiles, got " + gourd);
        helper.assertTrue(com.tranquoc.soulfellow.ai.FarmSeeds.fetchGourdSeeds(c, helper.getLevel(), true, 0, 0) == 0,
                "Stem row already full: no seeds taken");

        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.storable(c, new ItemStack(Items.BEETROOT_SEEDS)), "Farmer stores seeds too");
        helper.assertFalse(com.tranquoc.soulfellow.ai.CompanionStoreGoal.storable(c, new ItemStack(Items.BONE_MEAL)), "Farmer keeps bone meal");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.storable(c, new ItemStack(Items.BEETROOT)), "Farmer stores beetroots");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.storable(c, new ItemStack(Items.MELON_SLICE)), "Farmer stores melon slices");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionStoreGoal.storable(c, new ItemStack(Items.WHEAT)), "Farmer stores wheat");
        helper.succeed();
    }

    // Cây có cách mọc riêng của Garden Delight (có cài mod mới chạy được): Lá lốt chỉ gieo chỗ râm, Hồ tiêu chỉ nhân
    // giống quanh gốc chủ trồng, giống lấy trong túi rồi tới rương nhà. Dựng trên cao để không vướng bài thử bên cạnh.
    @GameTest(maxTicks = 200)
    public void farmerPlantsSpecialCrops(GameTestHelper helper) {
        helper.assertFalse(com.tranquoc.soulfellow.ai.SpecialCrops.isSpecial(Blocks.WHEAT), "Wheat is an ordinary crop");
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("gardendelight")) {
            helper.succeed();
            return;
        }
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        var lolot = gardenBlock("lolot_crop");
        var pepper = gardenBlock("pepper_vine");
        BlockPos o = helper.absolutePos(new BlockPos(3, 60, 3));
        for (BlockPos pos : BlockPos.betweenClosed(o.offset(-5, -1, -5), o.offset(5, -1, 5))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        BlockPos site = o.offset(0, 0, -2);
        level.setBlockAndUpdate(site, Blocks.COMPOSTER.defaultBlockState());
        // Hai ô ruộng: một ô có mái, một ô ngoài nắng.
        BlockPos dark = o.offset(2, 0, 0);
        BlockPos sunny = o.offset(-2, 0, 0);
        for (BlockPos pos : new BlockPos[]{dark, sunny}) {
            level.setBlockAndUpdate(pos.below(), Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7));
        }
        for (BlockPos pos : BlockPos.betweenClosed(dark.offset(-1, 4, -1), dark.offset(1, 4, 1))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        // Hai cột gỗ: một cột chủ đã trồng một gốc tiêu, cột kia để trống (nhà của chủ).
        BlockPos post = o.offset(1, 0, 3);
        BlockPos house = o.offset(-4, 0, -4);
        for (int y = 0; y < 2; y++) {
            level.setBlockAndUpdate(post.above(y), Blocks.OAK_LOG.defaultBlockState());
            level.setBlockAndUpdate(house.above(y), Blocks.OAK_LOG.defaultBlockState());
        }
        BlockPos mother = post.west();
        level.setBlockAndUpdate(mother, pepper.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, net.minecraft.core.Direction.EAST));
        level.setBlockAndUpdate(o.offset(-1, 0, 3), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(o.offset(-1, 0, 3));
        chest.setItem(0, new ItemStack(pepper.asItem(), 5));

        var owner = helper.makeMockServerPlayerInLevel(); // Nông dân chỉ làm việc khi chủ có mặt ở nhà
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5);
        owner.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 1.5);
        c.setHome(net.minecraft.core.GlobalPos.of(level.dimension(), o));
        c.setHomeBed(o.east());
        c.setProfession(com.tranquoc.soulfellow.entity.CompanionProfession.FARMER, true);
        c.setJobSite(site);
        c.getBag().clearContent();
        c.getBag().addItem(new ItemStack(lolot.asItem(), 3));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionPickup.isFarmItem(new ItemStack(pepper.asItem())), "Peppercorns are farm items");
        helper.assertFalse(com.tranquoc.soulfellow.ai.FarmSeeds.isSeed(level, new ItemStack(lolot.asItem()), o, true), "Lolot is not sown in the open field");
        // Chờ ánh sáng cập nhật dưới mái che.
        helper.runAfterDelay(20, () -> {
            var goal = new com.tranquoc.soulfellow.ai.CompanionJobGoal(c);
            c.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5);
            owner.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 1.5);
            helper.assertTrue(goal.canUse(), "Farmer finds a place for special crops: home=" + c.isAtHome() + " owner=" + (c.getOwnerPlayer() != null)
                    + " command=" + c.getCommand() + " night=" + c.isNightTime() + " eating=" + c.isEating() + " target=" + c.getTarget());
            goal.start();
            for (int i = 0; i < 60 && goal.canContinueToUse(); i++) {
                goal.tick();
            }
            goal.stop();
            int vines = 0;
            for (BlockPos pos : BlockPos.betweenClosed(o.offset(-5, 0, -5), o.offset(5, 3, 5))) {
                if (level.getBlockState(pos).is(pepper)) {
                    vines++;
                    helper.assertTrue(pos.distManhattan(post) <= 2, "Vines stay on the owner's pepper post: " + pos.subtract(o));
                }
            }
            helper.assertTrue(level.getBlockState(dark).is(lolot), "Lolot grows under the roof");
            helper.assertTrue(level.getBlockState(sunny).isAir(), "No lolot in the sun");
            helper.assertTrue(countBag(c, lolot.asItem()) == 2, "One lolot leaf used");
            helper.assertTrue(vines > 1 && chest.getItem(0).getCount() == 5 - (vines - 1), "Pepper from the chest: vines=" + vines + " left=" + chest.getItem(0).getCount());
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info("[SpecialCrops] vines={}, chest={}", vines, chest.getItem(0));
            for (BlockPos pos : BlockPos.betweenClosed(o.offset(-5, -1, -5), o.offset(5, 6, 5))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            level.getServer().getPlayerList().remove(owner);
            c.discard();
            helper.succeed();
        });
    }

    private static net.minecraft.world.level.block.Block gardenBlock(String path) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("gardendelight", path));
    }

    // ---------- Cổng Beta 1: đổi chiều không gian / unload chunk ----------

    // Mô phỏng đúng cách game đưa mob qua cổng (hoặc tải lại chunk): lưu bản cũ, xóa bản cũ với lý do tương ứng,
    // rồi thêm bản sao cùng UUID. Phải còn đúng một Companion, đủ đồ trong túi, đồ giữ hộ chủ và sổ ruộng.
    private static void leaveAndArrive(GameTestHelper helper, net.minecraft.world.entity.Entity.RemovalReason reason) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity original = ownedCompanion(helper, owner);
        original.getBag().setItem(3, new ItemStack(Items.DIAMOND, 5));
        original.stashOwnerItem(new ItemStack(Items.GOLD_INGOT, 2));
        BlockPos plot = helper.absolutePos(new BlockPos(2, 0, 2));
        original.registerFarmPlot(plot);
        UUID id = original.getCompanionId();
        helper.runAfterDelay(5, () -> {
            SoulfellowEntity arrived = loadCopy(helper, save(helper, original)); // cùng UUID, như game sao chép
            Vec3 at = original.position();
            original.remove(reason);
            helper.runAfterDelay(2, () -> {
                arrived.setPos(at.x, at.y, at.z);
                helper.assertTrue(helper.getLevel().addFreshEntity(arrived), "Arrived copy is added to the world");
                helper.runAfterDelay(5, () -> {
                    helper.assertTrue(arrived.isAlive(), "Arrived copy stays");
                    helper.assertTrue(registry(helper).findLoaded(helper.getLevel().getServer(), id) == arrived,
                            "Registry points at the arrived copy");
                    helper.assertTrue(registry(helper).getRecord(id).state() == RecordState.LOADED, "Record is LOADED again");
                    long copies = helper.getLevel().getEntitiesOfClass(SoulfellowEntity.class,
                            arrived.getBoundingBox().inflate(16.0), e -> id.equals(e.getCompanionId())).size();
                    helper.assertTrue(copies == 1, "Exactly one companion, got " + copies);
                    helper.assertTrue(arrived.getBag().getItem(3).is(Items.DIAMOND) && arrived.getBag().getItem(3).getCount() == 5,
                            "Bag kept its diamonds");
                    helper.assertTrue(arrived.getOwnerStash().size() == 1 && arrived.getOwnerStash().get(0).is(Items.GOLD_INGOT)
                            && arrived.getOwnerStash().get(0).getCount() == 2, "Owner stash kept");
                    helper.assertTrue(arrived.getFarmPlots().contains(plot), "Farm plots kept");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(maxTicks = 100)
    public void dimensionChangeKeepsOneCompanion(GameTestHelper helper) {
        leaveAndArrive(helper, net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION);
    }

    @GameTest(maxTicks = 100)
    public void chunkReloadKeepsOneCompanion(GameTestHelper helper) {
        leaveAndArrive(helper, net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
    }

    @GameTest
    public void portalFollowRules(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        Vec3 near = c.position().add(10.0, 0.0, 0.0);
        Vec3 far = c.position().add(40.0, 0.0, 0.0);
        helper.assertTrue(com.tranquoc.soulfellow.ai.PortalFollow.shouldFollow(c, near), "Following companion near the portal follows");
        helper.assertFalse(com.tranquoc.soulfellow.ai.PortalFollow.shouldFollow(c, far), "Companion 40 blocks away stays");
        c.setCommand(com.tranquoc.soulfellow.control.Command.STAY);
        helper.assertFalse(com.tranquoc.soulfellow.ai.PortalFollow.shouldFollow(c, near), "Staying companion stays");
        helper.assertFalse(c.canUsePortal(false), "Companion never walks through a portal on its own");
        helper.succeed();
    }

    // ---------- Mùa vụ: tốc độ lớn, cuối mùa, nhổ cây trái mùa ----------

    @GameTest
    public void seasonalGrowthRules(GameTestHelper helper) {
        var carrots = Blocks.CARROTS.defaultBlockState();
        var melonStem = Blocks.MELON_STEM.defaultBlockState();
        var berries = Blocks.SWEET_BERRY_BUSH.defaultBlockState();
        helper.assertTrue(CropSeasonRegistry.growth(carrots, Season.SPRING, true) == CropSeasonRegistry.Growth.NORMAL, "Carrots in spring: normal");
        helper.assertTrue(CropSeasonRegistry.growth(carrots, Season.SUMMER, true) == CropSeasonRegistry.Growth.SLOW, "Carrots in summer: slow");
        // Thân bí/dưa không phải CropBlock nhưng vẫn theo lịch mùa.
        helper.assertTrue(CropSeasonRegistry.growth(melonStem, Season.WINTER, true) == CropSeasonRegistry.Growth.STOPPED, "Melon stem outdoors in winter: stopped");
        helper.assertTrue(CropSeasonRegistry.growth(melonStem, Season.WINTER, false) == CropSeasonRegistry.Growth.SLOW, "Melon stem under a roof in winter: slow");
        helper.assertTrue(CropSeasonRegistry.growth(berries, Season.SUMMER, true) == CropSeasonRegistry.Growth.NORMAL, "Sweet berries in summer: normal");
        helper.assertTrue(CropSeasonRegistry.growth(berries, Season.SPRING, true) == CropSeasonRegistry.Growth.SLOW, "Sweet berries in spring: slow");
        helper.assertTrue(CropSeasonRegistry.growth(Blocks.SUGAR_CANE.defaultBlockState(), Season.SPRING, true) == CropSeasonRegistry.Growth.NORMAL, "Sugar cane in spring: normal");
        helper.assertTrue(CropSeasonRegistry.growth(Blocks.COCOA.defaultBlockState(), Season.WINTER, true) == CropSeasonRegistry.Growth.STOPPED, "Cocoa outdoors in winter: stopped");
        for (Season season : Season.values()) {
            helper.assertTrue(CropSeasonRegistry.growth(Blocks.WHEAT.defaultBlockState(), season, true) == CropSeasonRegistry.Growth.NORMAL, "Wheat grows all year");
            helper.assertTrue(CropSeasonRegistry.growth(Blocks.STONE.defaultBlockState(), season, true) == CropSeasonRegistry.Growth.NORMAL, "Non-crops are untouched");
        }
        var random = net.minecraft.util.RandomSource.create(1L);
        int slowTicks = 0;
        for (int i = 0; i < 400; i++) {
            helper.assertTrue(CropSeasonRegistry.allowsTick(CropSeasonRegistry.Growth.NORMAL, random), "Normal always ticks");
            helper.assertFalse(CropSeasonRegistry.allowsTick(CropSeasonRegistry.Growth.STOPPED, random), "Stopped never ticks");
            if (CropSeasonRegistry.allowsTick(CropSeasonRegistry.Growth.SLOW, random)) {
                slowTicks++;
            }
        }
        helper.assertTrue(slowTicks > 50 && slowTicks < 150, "Slow growth is about 1/4, got " + slowTicks + "/400");
        helper.succeed();
    }

    @GameTest
    public void seasonalCalendarListsNewCrops(GameTestHelper helper) {
        var summer = CropSeasonRegistry.plantableIn(Season.SUMMER);
        helper.assertTrue(summer.contains(Blocks.MELON_STEM) && summer.contains(Blocks.PUMPKIN_STEM), "Gourds in summer");
        helper.assertTrue(summer.contains(Blocks.SWEET_BERRY_BUSH) && summer.contains(Blocks.COCOA) && summer.contains(Blocks.SUGAR_CANE), "Berries, cocoa, cane in summer");
        helper.assertTrue(summer.contains(Blocks.WHEAT), "Wheat every season");
        helper.assertFalse(summer.contains(Blocks.CARROTS), "No carrots in summer");
        helper.assertTrue(CropSeasonRegistry.knownCrops().contains(Blocks.SUGAR_CANE), "Calendar knows sugar cane");
        helper.succeed();
    }

    @GameTest
    public void goHomeChatCommand(GameTestHelper helper) {
        var parse = (java.util.function.Function<String, com.tranquoc.soulfellow.command.ChatCommands.Intent>)
                com.tranquoc.soulfellow.command.ChatCommands::parse;
        helper.assertTrue(parse.apply("ve nha nao") == com.tranquoc.soulfellow.command.ChatCommands.Intent.GO_HOME, "ve nha nao");
        helper.assertTrue(parse.apply("di ve nha thoi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.GO_HOME, "di ve nha thoi");
        helper.assertTrue(parse.apply("go home") == com.tranquoc.soulfellow.command.ChatCommands.Intent.GO_HOME, "go home");
        helper.assertTrue(parse.apply("day la nha") == com.tranquoc.soulfellow.command.ChatCommands.Intent.HOME_SET, "day la nha stays HOME_SET");
        helper.succeed();
    }

    @GameTest
    public void builtInSongsLoad(GameTestHelper helper) {
        com.tranquoc.soulfellow.music.Songs.reload();
        var songs = com.tranquoc.soulfellow.music.Songs.all();
        helper.assertTrue(songs.size() >= 5, "Built-in songs load: " + songs.size());
        var twinkle = com.tranquoc.soulfellow.music.Songs.find("ngoi sao nho", net.minecraft.util.RandomSource.create(1L));
        helper.assertTrue(twinkle != null && twinkle.notes().size() > 40, "Twinkle has its notes");
        helper.assertTrue(twinkle.notes().stream().allMatch(n -> n.pitch() >= 0 && n.pitch() <= 24), "Pitches fit a note block");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.isMusicCommand("choi nhac di"), "choi nhac di");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.isMusicCommand("bat dia"), "bat dia");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.isMusicCommand("tat nhac"), "tat nhac");
        helper.assertFalse(com.tranquoc.soulfellow.command.ChatCommands.isMusicCommand("di theo minh"), "follow is not music");
        helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.isMusicCommand("xay may nhac bai ngoi sao nho"), "build machine");
        var machine = com.tranquoc.soulfellow.music.MusicMachine.build(twinkle);
        long notes = machine.blocks().stream().filter(e -> e.state().is(Blocks.NOTE_BLOCK)).count();
        long repeaters = machine.blocks().stream().filter(e -> e.state().is(Blocks.REPEATER)).count();
        helper.assertTrue(notes > 30, "Machine has note blocks: " + notes);
        helper.assertTrue(repeaters > 10, "Machine has repeaters: " + repeaters);
        helper.assertTrue(machine.blocks().stream().anyMatch(e -> e.state().is(Blocks.STONE_BUTTON)), "Machine has a button");
        helper.assertTrue(com.tranquoc.soulfellow.blueprint.Blueprints.get(machine.id()) != null, "Machine blueprint is registered");
        helper.succeed();
    }

    @GameTest
    public void glassRoofCountsAsGreenhouse(GameTestHelper helper) {
        BlockPos farm = new BlockPos(1, 1, 1);
        helper.setBlock(farm, Blocks.FARMLAND);
        BlockPos crop = helper.absolutePos(farm.above());
        // (Khu kiểm tra có thể nằm dưới khu khác nên không kiểm "ngoài trời"; chỉ kiểm mái Kính được tính là mái.)
        helper.setBlock(farm.above(3), Blocks.GLASS);
        helper.assertTrue(com.tranquoc.soulfellow.season.CropSeasonRegistry.roofed(helper.getLevel(), crop),
                "Glass roof 3 blocks above the farmland counts as a greenhouse");
        helper.succeed();
    }

    @GameTest
    public void builtInBlueprintsLoad(GameTestHelper helper) {
        com.tranquoc.soulfellow.blueprint.Blueprints.reload();
        var house = com.tranquoc.soulfellow.blueprint.Blueprints.get("soulfellow:small_house");
        helper.assertTrue(house != null, "Small house blueprint loads");
        helper.assertTrue(house.sizeX() == 7 && house.sizeY() == 7 && house.sizeZ() == 7, "Small house size");
        helper.assertTrue(house.blocks().stream().anyMatch(e -> e.state().is(Blocks.OAK_DOOR)), "Door parsed from palette");
        helper.assertTrue(house.blocks().stream().anyMatch(e -> e.state().is(Blocks.OAK_LOG)), "Logs parsed");
        helper.assertTrue(!house.empty().isEmpty(), "Inside of the house must stay empty");
        helper.assertTrue(house.blocks().get(0).pos().getY() == 0, "Blocks are sorted bottom-up");
        helper.assertTrue(com.tranquoc.soulfellow.blueprint.Blueprints.get("soulfellow:animal_pen") != null, "Animal pen loads");
        helper.assertTrue(com.tranquoc.soulfellow.blueprint.Blueprints.get("soulfellow:greenhouse_roof") != null, "Greenhouse roof loads");
        // Hướng: nhìn về Tây thì phía trước bản vẽ (+Z) quay về Tây (-X).
        var rot = net.minecraft.world.level.block.Rotation.values()[
                com.tranquoc.soulfellow.item.BlueprintItem.rotationFor(net.minecraft.core.Direction.WEST)];
        BlockPos front = house.worldPos(BlockPos.ZERO, rot, new BlockPos(0, 0, 1));
        helper.assertTrue(front.equals(new BlockPos(-1, 0, 0)), "Blueprint front follows the facing");
        helper.succeed();
    }

    @GameTest
    public void moddedCropSeasonsGuessedFromName(GameTestHelper helper) {
        var spring = Season.SPRING;
        var summer = Season.SUMMER;
        var autumn = Season.AUTUMN;
        var winter = Season.WINTER;
        java.util.function.BiFunction<String, java.util.Set<Season>, Boolean> is =
                (id, want) -> want.equals(com.tranquoc.soulfellow.season.CropCalendar.guessFromName(id));
        helper.assertTrue(is.apply("gardendelight:water_spinach_crop", java.util.EnumSet.of(spring, summer)), "Water spinach: spring, summer");
        helper.assertTrue(is.apply("expandeddelight:sweet_potato_crop", java.util.EnumSet.of(summer, autumn)), "Sweet potato before potato");
        helper.assertTrue(is.apply("farmersdelight:budding_tomatoes", java.util.EnumSet.of(summer)), "Plural tomatoes");
        helper.assertTrue(is.apply("somemod:strawberries", java.util.EnumSet.of(spring)), "Plural strawberries");
        helper.assertTrue(is.apply("somemod:green_onion_crop", java.util.EnumSet.of(spring, summer, autumn)), "Green onion before onion");
        helper.assertTrue(is.apply("expandeddelight:asparagus_crop", java.util.EnumSet.of(spring)), "Asparagus keeps its final s");
        helper.assertTrue(is.apply("culturaldelights:fruiting_avocado_leaves", java.util.EnumSet.of(summer, autumn)), "Avocado");
        helper.assertTrue(is.apply("trailandtales_delight:budding_lantern_fruit", java.util.EnumSet.of(summer, autumn)), "Lantern fruit");
        helper.assertTrue(is.apply("frightsdelight:soul_berry_bush", java.util.EnumSet.of(autumn)), "Soul berries only in autumn");
        helper.assertTrue(is.apply("gardendelight:kale_crop", java.util.EnumSet.of(spring, autumn, winter)), "Kale is a cool-season crop");
        helper.assertTrue(is.apply("mynethersdelight:unknown_thing", java.util.EnumSet.allOf(Season.class)), "Nether mods have no seasons");
        helper.assertTrue(com.tranquoc.soulfellow.season.CropCalendar.guessFromName("somemod:mystery_crop") == null, "Unknown names stay unlisted");
        helper.assertFalse(com.tranquoc.soulfellow.season.CropCalendar.isModdedCrop(Blocks.CARROTS.defaultBlockState()), "Vanilla crops use tags only");
        helper.assertFalse(com.tranquoc.soulfellow.season.CropCalendar.isCropLike(Blocks.OAK_LEAVES.defaultBlockState()), "Plain leaves have no age");
        helper.assertFalse(com.tranquoc.soulfellow.season.CropCalendar.isCropLike(Blocks.LILY_PAD.defaultBlockState()), "Plain lily pads have no age");
        helper.assertTrue(is.apply("gardendelight:lychee_leaves", java.util.EnumSet.of(summer)), "Lychee leaves");
        helper.assertTrue(is.apply("gardendelight:lotus", java.util.EnumSet.of(summer)), "Lotus");
        helper.succeed();
    }

    @GameTest
    public void farmerSeasonChangeRules(GameTestHelper helper) {
        helper.assertFalse(CropSeasonRegistry.seasonEnding(21), "Day 21 is not the season end");
        helper.assertTrue(CropSeasonRegistry.seasonEnding(22), "Last 3 days are the season end");
        helper.assertTrue(CropSeasonRegistry.lastsIntoNext(Blocks.POTATOES, Season.AUTUMN), "Potatoes last into winter");
        helper.assertFalse(CropSeasonRegistry.lastsIntoNext(Blocks.PUMPKIN_STEM, Season.AUTUMN), "Pumpkins do not last into winter");
        var carrots = Blocks.CARROTS.defaultBlockState();
        // Đầu mùa: nhổ cây non trái mùa (chưa quá nửa đời); cây đã lớn để yên cho chín chậm.
        helper.assertTrue(CropSeasonRegistry.shouldUproot(carrots, Season.SUMMER, 2, true, 2, 7), "Young carrots early in summer: uproot");
        helper.assertFalse(CropSeasonRegistry.shouldUproot(carrots, Season.SUMMER, 5, true, 2, 7), "After the first days: keep");
        helper.assertFalse(CropSeasonRegistry.shouldUproot(carrots, Season.SUMMER, 2, true, 5, 7), "Grown carrots: keep");
        helper.assertFalse(CropSeasonRegistry.shouldUproot(carrots, Season.SPRING, 1, true, 0, 7), "In season: keep");
        helper.assertFalse(CropSeasonRegistry.shouldUproot(carrots, Season.SUMMER, 1, true, 7, 7), "Ripe crops are harvested, not uprooted");
        // Mùa Đông: ngoài trời cây trái mùa ngừng lớn → nhổ; dưới mái che vẫn lớn → để yên.
        var stem = Blocks.PUMPKIN_STEM.defaultBlockState();
        helper.assertTrue(CropSeasonRegistry.shouldUproot(stem, Season.WINTER, 10, true, 6, 7), "Outdoors in winter: uproot");
        helper.assertFalse(CropSeasonRegistry.shouldUproot(stem, Season.WINTER, 10, false, 6, 7), "Greenhouse in winter: keep");
        helper.succeed();
    }

    @GameTest
    public void braceletFitsInBundleWithOtherItems(GameTestHelper helper) {
        var contents = new net.minecraft.world.item.component.BundleContents.Mutable();
        for (int i = 0; i < 3; i++) {
            helper.assertTrue(contents.tryInsert(new net.minecraft.world.item.ItemStack(com.tranquoc.soulfellow.registry.ModItems.BOND_BRACELET)) == 1,
                    "Bracelet " + (i + 1) + " goes into the bundle");
        }
        helper.assertTrue(contents.tryInsert(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 16)) == 16,
                "Torches still fit next to the bracelets");
        helper.assertTrue(contents.weight().compareTo(org.apache.commons.lang3.math.Fraction.getFraction(7, 16)) == 0,
                "3 bracelets (3/16) + 16 torches (4/16) = 7/16, got " + contents.weight());
        helper.succeed();
    }

    // ---------- Đánh rồng Ender ----------

    @GameTest
    public void companionDamagesDragonHead(GameTestHelper helper) {
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        // Thuộc tính của kiếm chỉ được cộng ở tick sau, nên đặt thẳng sát thương gốc 8 (như Kiếm kim cương + chút).
        companion.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(8.0);
        var dragon = helper.spawnWithNoFreeWill(EntityTypes.ENDER_DRAGON, 3, 3, 3);
        float before = dragon.getHealth();
        companion.doHurtTarget(helper.getLevel(), dragon.head);
        float afterHead = dragon.getHealth();
        dragon.discard();
        // Trước đây rồng bỏ qua mọi đòn không phải của người chơi; giờ đòn của Companion trừ máu như người chơi.
        helper.assertTrue(afterHead < before, "Companion hit on the dragon head must hurt it: " + before + " -> " + afterHead);
        // Đầu nhận đủ 8; nếu bị tính như thân thì chỉ 8/4 + 1 = 3.
        helper.assertTrue(before - afterHead >= 7.5F, "Head takes full damage (8), got " + (before - afterHead));
        helper.succeed();
    }

    @GameTest
    public void dragonFightRules(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.ai.DragonFight.TAKEOFF_DAMAGE == 50.0F, "Dragon takes off after 1/4 of 200 HP");
        helper.assertTrue(com.tranquoc.soulfellow.ai.DragonFight.BED_TIER == 5, "Bed one-cycle unlocks at Emerald");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionDragonGoal.horizontal(3, 1) == net.minecraft.core.Direction.EAST, "East");
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionDragonGoal.horizontal(-1, -4) == net.minecraft.core.Direction.NORTH, "North");
        floor(helper);
        var crystal = helper.spawn(EntityTypes.END_CRYSTAL, 2, 2, 2);
        helper.assertFalse(com.tranquoc.soulfellow.ai.DragonFight.isCaged(helper.getLevel(), crystal), "Open crystal is not caged");
        helper.setBlock(3, 2, 2, Blocks.IRON_BARS);
        helper.assertTrue(com.tranquoc.soulfellow.ai.DragonFight.isCaged(helper.getLevel(), crystal), "Iron Bars around: caged, owner's job");
        crystal.discard();
        helper.succeed();
    }

    // ---------- Trò chuyện ----------

    @GameTest
    public void talkIntentsParse(GameTestHelper helper) {
        java.util.function.Function<String, com.tranquoc.soulfellow.command.ChatCommands.Intent> p =
                t -> com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(t));
        helper.assertTrue(p.apply("") == com.tranquoc.soulfellow.command.ChatCommands.Intent.GREET, "chỉ gọi tên = chào");
        helper.assertTrue(p.apply("ơi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.GREET, "ơi");
        helper.assertTrue(p.apply("cảm ơn nhé") == com.tranquoc.soulfellow.command.ChatCommands.Intent.THANKS, "cảm ơn");
        helper.assertTrue(p.apply("giỏi lắm") == com.tranquoc.soulfellow.command.ChatCommands.Intent.PRAISE, "giỏi lắm");
        helper.assertTrue(p.apply("đồ ngốc") == com.tranquoc.soulfellow.command.ChatCommands.Intent.SCOLD, "đồ ngốc");
        helper.assertTrue(p.apply("chúc ngủ ngon") == com.tranquoc.soulfellow.command.ChatCommands.Intent.GOODNIGHT, "ngủ ngon");
        helper.assertTrue(p.apply("kể chuyện cười đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.JOKE, "chuyện cười");
        helper.assertTrue(p.apply("kể chuyện đi") == com.tranquoc.soulfellow.command.ChatCommands.Intent.STORY, "kể chuyện");
        helper.assertTrue(p.apply("mình buồn quá") == com.tranquoc.soulfellow.command.ChatCommands.Intent.COMFORT, "buồn");
        helper.assertTrue(p.apply("bạn thích gì") == com.tranquoc.soulfellow.command.ChatCommands.Intent.LIKE, "thích gì");
        helper.assertTrue(p.apply("giỏi lắm, đi theo mình") == com.tranquoc.soulfellow.command.ChatCommands.Intent.FOLLOW, "lệnh thắng câu xã giao");
        helper.assertTrue(p.apply("hôm qua bạn mơ thấy gì") == com.tranquoc.soulfellow.command.ChatCommands.Intent.UNKNOWN, "câu lạ để AI");
        helper.succeed();
    }

    @GameTest
    public void talkVoicesAndLinesComplete(GameTestHelper helper) {
        helper.assertTrue(com.tranquoc.soulfellow.talk.Voice.of(TraitView.of(Trait.GRUMPY, Trait.TALKATIVE))
                == com.tranquoc.soulfellow.talk.Voice.GRUMPY, "Cộc cằn quyết định giọng");
        helper.assertTrue(com.tranquoc.soulfellow.talk.Voice.of(TraitView.of(Trait.QUIET))
                == com.tranquoc.soulfellow.talk.Voice.QUIET, "Ít nói");
        helper.assertTrue(com.tranquoc.soulfellow.talk.Voice.chattiness(TraitView.of(Trait.TALKATIVE)) < 1.0F
                && com.tranquoc.soulfellow.talk.Voice.chattiness(TraitView.of(Trait.QUIET)) > 1.0F, "Nói nhiều / Ít nói đổi nhịp");
        for (String lang : new String[]{"vi_vn", "en_us"}) {
            com.google.gson.JsonObject json = readLang(lang);
            for (com.tranquoc.soulfellow.talk.Topic topic : com.tranquoc.soulfellow.talk.Topic.values()) {
                for (com.tranquoc.soulfellow.talk.Voice voice : com.tranquoc.soulfellow.talk.Voice.values()) {
                    for (int v = 1; v <= topic.variants(); v++) {
                        String key = topic.langKey(voice, v);
                        helper.assertTrue(json.has(key), lang + " missing " + key);
                        String calm = topic.langKey(voice, v, true); // Yên bình: không nhắc quái (chuyện cười thì được)
                        helper.assertTrue(json.has(calm), lang + " missing " + calm);
                        if (topic != com.tranquoc.soulfellow.talk.Topic.JOKE && topic != com.tranquoc.soulfellow.talk.Topic.IDLE) {
                            helper.assertFalse(json.get(calm).getAsString().toLowerCase(java.util.Locale.ROOT)
                                    .matches(".*(quái|zombie|creeper|phantom|monster|canh chừng|canh gác| canh|keep watch|on watch|guard).*"),
                                    lang + " mentions monsters in Peaceful: " + calm);
                        }
                    }
                }
            }
            for (com.tranquoc.soulfellow.entity.CompanionMemories.Kind kind : com.tranquoc.soulfellow.entity.CompanionMemories.Kind.values()) {
                String key = "soulfellow.talk.recall." + kind.name().toLowerCase(java.util.Locale.ROOT);
                helper.assertTrue(json.has(key), lang + " missing " + key);
            }
        }
        helper.succeed();
    }

    @GameTest
    public void talkAiReplyParsing(GameTestHelper helper) {
        var r = com.tranquoc.soulfellow.talk.CompanionChatAI.parseContent("{\"say\": \"Đi thôi!\", \"action\": \"follow\"}");
        helper.assertTrue(r != null && r.say().equals("Đi thôi!") && r.action().equals("FOLLOW"), "JSON reply");
        helper.assertTrue(com.tranquoc.soulfellow.talk.CompanionChatAI.toIntent(r.action())
                == com.tranquoc.soulfellow.command.ChatCommands.Intent.FOLLOW, "action → lệnh");
        helper.assertTrue(com.tranquoc.soulfellow.talk.CompanionChatAI.toIntent("TILL_ALL_SEEDS") == null, "lệnh ngoài danh sách bị bỏ");
        helper.assertTrue(com.tranquoc.soulfellow.talk.CompanionChatAI.toIntent("NONE") == null, "NONE");
        var plain = com.tranquoc.soulfellow.talk.CompanionChatAI.parseContent("Chào bạn");
        helper.assertTrue(plain != null && plain.say().equals("Chào bạn") && plain.action().equals("NONE"), "chữ thường");
        String body = "{\"choices\":[{\"message\":{\"content\":\"{\\\"say\\\":\\\"Ừ\\\",\\\"action\\\":\\\"NONE\\\"}\"}}]}";
        var full = com.tranquoc.soulfellow.talk.CompanionChatAI.parse(body);
        helper.assertTrue(full != null && full.say().equals("Ừ"), "Chat Completions body");
        helper.succeed();
    }

    @GameTest
    public void talkMutedAndSaves(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.runMuted(() -> c.tellOwner(net.minecraft.network.chat.Component.literal("x")));
        c.getTalk().reply(c, com.tranquoc.soulfellow.talk.Topic.GREET);
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(copy.getTalk().seenBiomes().equals(c.getTalk().seenBiomes()), "Biomes survive saving");
        helper.succeed();
    }

    // ---------- Xưng hô ----------

    @GameTest
    public void addressFollowsOwner(GameTestHelper helper) {
        var em = com.tranquoc.soulfellow.talk.CompanionAddress.detect("Kit em đi theo anh nhé", "Kit");
        helper.assertTrue(em != null && em.pair() == com.tranquoc.soulfellow.entity.PronounPair.EM_ANH_CHI && em.ownerTitle().equals("anh"),
                "em đi theo anh → em – anh");
        var anh = com.tranquoc.soulfellow.talk.CompanionAddress.detect("chị ơi đợi em với", "Kit");
        helper.assertTrue(anh != null && anh.pair() == com.tranquoc.soulfellow.entity.PronounPair.ANH_CHI_EM, "chị ơi đợi em → chị – em");
        var cau = com.tranquoc.soulfellow.talk.CompanionAddress.detect("cậu đi theo tớ", "Kit");
        helper.assertTrue(cau != null && cau.pair() == com.tranquoc.soulfellow.entity.PronounPair.TO_CAU, "tớ – cậu");
        var may = com.tranquoc.soulfellow.talk.CompanionAddress.detect("mày đi theo tao", "Kit");
        helper.assertTrue(may != null && may.pair() == com.tranquoc.soulfellow.entity.PronounPair.TAO_MAY, "tao – mày");
        helper.assertTrue(com.tranquoc.soulfellow.talk.CompanionAddress.detect("Kit đi theo", "Kit") == null, "không rõ thì giữ nguyên");
        helper.assertTrue(com.tranquoc.soulfellow.talk.CompanionAddress.detect("Anh ơi", "Anh") == null, "tên bạn đồng hành không tính");
        var callMe = com.tranquoc.soulfellow.talk.CompanionAddress.explicit("Kit gọi mình là chị nhé");
        helper.assertTrue(callMe != null && callMe.pair() == com.tranquoc.soulfellow.entity.PronounPair.EM_ANH_CHI && callMe.ownerTitle().equals("chị"),
                "gọi mình là chị");
        var self = com.tranquoc.soulfellow.talk.CompanionAddress.explicit("Kit xưng tớ đi");
        helper.assertTrue(self != null && self.pair() == com.tranquoc.soulfellow.entity.PronounPair.TO_CAU, "xưng tớ");
        helper.assertTrue(com.tranquoc.soulfellow.entity.PronounPair.byTraits(com.tranquoc.soulfellow.talk.Voice.GRUMPY)
                == com.tranquoc.soulfellow.entity.PronounPair.TAO_MAY, "Cộc cằn mặc định tao – mày");

        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        c.setAddress(com.tranquoc.soulfellow.entity.PronounPair.EM_ANH_CHI, "chị");
        var out = com.tranquoc.soulfellow.talk.CompanionAddress.personalize(c,
                net.minecraft.network.chat.Component.translatable("soulfellow.till.sow_done", 5));
        var tc = (net.minecraft.network.chat.contents.TranslatableContents) out.getContents();
        helper.assertTrue(tc.getArgs().length == 14 && tc.getArgs()[0].equals(5) && "em".equals(tc.getArgs()[10])
                && "Em".equals(tc.getArgs()[11]) && "chị".equals(tc.getArgs()[12]) && "Chị".equals(tc.getArgs()[13]), "Pronouns filled after own args");
        SoulfellowEntity copy = loadCopy(helper, save(helper, c));
        helper.assertTrue(copy.getPronouns() == com.tranquoc.soulfellow.entity.PronounPair.EM_ANH_CHI && copy.getOwnerTitle().equals("chị"),
                "Address survives saving");
        helper.succeed();
    }

    // ---------- Lò luyện kim ----------

    @GameTest
    public void blastFurnaceComesFirstOnceThereIsIron(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.getBag().addItem(new ItemStack(Items.STONE_AXE));
        companion.getBag().addItem(new ItemStack(Items.FURNACE));
        companion.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        companion.getBag().addItem(new ItemStack(Items.COBBLESTONE, 5));
        companion.getBag().addItem(new ItemStack(Items.IRON_INGOT, 8));
        companion.getBag().addItem(new ItemStack(Items.OAK_LOG, 16)); // đủ gỗ cho đồ và nhiên liệu
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.wantsBlastFurnace(companion), "Iron in hand: wants a Blast Furnace");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.smoothStoneShort(companion) == 3, "Needs 3 Smooth Stone");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.stoneToSmelt(companion) == Items.COBBLESTONE,
                "Smelts Cobblestone first");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.nextJob(companion)
                == com.tranquoc.soulfellow.entity.CompanionProgression.Job.SMELT, "Goes to smelt stone");
        companion.getBag().addItem(new ItemStack(Items.SMOOTH_STONE, 3));
        ItemStack made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(companion, helper.getLevel());
        helper.assertTrue(made.is(Items.BLAST_FURNACE), "Blast Furnace is crafted before iron gear, got " + made);
        helper.assertTrue(!com.tranquoc.soulfellow.entity.CompanionProgression.wantsBlastFurnace(companion), "Done");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.stoneAgeDone(companion), "Blast Furnace counts as a furnace");
        helper.succeed();
    }

    // Thời tiết thường: nồm ẩm, sương giá làm lạnh đi; không có gì thì không đổi nhiệt độ; tên các kiểu đọc được;
    // gió mỗi ngày một hướng (độ dài 1).
    @GameTest
    public void ambientWeatherEffects(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(1, 1, 1));
        try {
            com.tranquoc.soulfellow.weather.AmbientWeather.setOverride(com.tranquoc.soulfellow.weather.AmbientWeather.HUMID
                    | com.tranquoc.soulfellow.weather.AmbientWeather.FROST);
            helper.assertTrue(com.tranquoc.soulfellow.weather.AmbientWeather.temperatureShift(level, abs) < 0, "Humid / frost are colder");
            helper.assertTrue(com.tranquoc.soulfellow.weather.AmbientWeather.describe(
                    com.tranquoc.soulfellow.weather.AmbientWeather.active()).contains("humid"), "Describe flags");
            com.tranquoc.soulfellow.weather.AmbientWeather.setOverride(0);
            helper.assertTrue(com.tranquoc.soulfellow.weather.AmbientWeather.temperatureShift(level, abs) == 0, "Calm: no shift");
            helper.assertFalse(com.tranquoc.soulfellow.weather.AmbientWeather.frostSlows(level, abs), "Calm: crops not slowed");
        } finally {
            com.tranquoc.soulfellow.weather.AmbientWeather.setOverride(-1);
        }
        double windLength = com.tranquoc.soulfellow.weather.AmbientWeather.wind(level).length();
        helper.assertTrue(Math.abs(windLength - 1.0) < 1.0E-6, "Wind is a unit vector: " + windLength);
        helper.succeed();
    }

    // Mọi loại Ván của game đều có kiểu vòng riêng, đủ hình; thêm gỗ mới mà quên thì lỗi ở đây (gỗ Dương từng thành gỗ Sồi).
    @GameTest
    public void everyPlankHasBraceletStyle(GameTestHelper helper) {
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals("minecraft") || !id.getPath().endsWith("_planks")) {
                continue;
            }
            String wood = id.getPath().substring(0, id.getPath().length() - "_planks".length());
            helper.assertTrue(com.tranquoc.soulfellow.item.BraceletStyle.WOODS.contains(wood), "No bracelet for " + wood);
            for (String stone : com.tranquoc.soulfellow.item.BraceletStyle.STONES) {
                for (String file : new String[]{"models/item/bracelet/ring/%s.json", "models/item/bracelet/ring_3d/%s.json",
                        "textures/item/bracelet/ring/%s.png", "textures/block/bracelet_ring/%s.png", "textures/entity/bracelet/band/%s.png"}) {
                    String path = "/assets/soulfellow/" + file.formatted(wood + "_" + stone);
                    helper.assertTrue(com.tranquoc.soulfellow.item.BraceletStyle.class.getResource(path) != null, "Missing " + path);
                }
            }
        }
        helper.succeed();
    }

    // Yên bình: khát chậm hẳn (như đói không tụt); độ khó khác giữ nguyên.
    @GameTest
    public void thirstIsSlowOnPeaceful(GameTestHelper helper) {
        var level = helper.getLevel();
        var before = level.getDifficulty();
        try {
            level.getServer().setDifficulty(net.minecraft.world.Difficulty.PEACEFUL, true);
            float calm = com.tranquoc.soulfellow.survival.Thirst.calm(level);
            helper.assertTrue(calm > 0 && calm <= 0.2F, "Peaceful: thirst is slow, got " + calm);
            level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
            helper.assertTrue(com.tranquoc.soulfellow.survival.Thirst.calm(level) == 1.0F, "Normal: unchanged");
        } finally {
            level.getServer().setDifficulty(before, true);
        }
        helper.succeed();
    }

    // Thời tiết cực đoan: nắng nóng làm nóng và khát thêm, bão tuyết làm lạnh ngoài trời; gió lốc xoáy, hút vào và nhấc
    // lên trong cột gió, ngoài cột gió không có lực; mưa đá có kiểu sát thương riêng.
    @GameTest
    public void extremeWeatherEffects(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(1, 1, 1));
        try {
            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.HEATWAVE, 0, 0);
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.temperatureShift(level, abs) > 0, "Heat wave is hotter");
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.extraThirst(level, abs) > 0, "Heat wave: thirstier");
            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.BLIZZARD, 0, 0);
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.temperatureShift(level, abs) <= 0, "Blizzard never warms");
            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(null, 0, 0);
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.active() != com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.HEATWAVE
                    || com.tranquoc.soulfellow.weather.ExtremeWeather.temperatureShift(level, abs) > 0, "Override cleared");
        } finally {
            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(null, 0, 0);
        }
        net.minecraft.world.phys.Vec3 inside = com.tranquoc.soulfellow.weather.ExtremeWeather.tornadoForce(
                new net.minecraft.world.phys.Vec3(4, 65, 0), 0, 0, 64);
        helper.assertTrue(inside.y > 0, "Tornado lifts: " + inside);
        helper.assertTrue(inside.x < 0, "Tornado pulls inward: " + inside);
        helper.assertTrue(Math.abs(inside.z) > 0.01, "Tornado spins: " + inside);
        helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.tornadoForce(
                new net.minecraft.world.phys.Vec3(20, 65, 0), 0, 0, 64) == net.minecraft.world.phys.Vec3.ZERO, "Far away: no force");
        helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.hailSource(level).is(
                com.tranquoc.soulfellow.weather.ExtremeWeather.HAIL_DAMAGE), "Hail damage type is registered");
        helper.succeed();
    }

    // Gói 6: rét đậm lạnh cả trong nhà, cây ngoài trời ngừng lớn (nhà kính chậm); hạn hán nóng, khát thêm, cây chậm,
    // tưới ruộng chỉ ±1; bão lớn có gió giật, lạnh ngoài trời; mùa bão / giữa Đông đúng ngày.
    @GameTest
    public void extremeWeatherPack6(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(1, 1, 1));
        var random = net.minecraft.util.RandomSource.create(42L);
        try {
            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.COLD_SNAP, 0, 0);
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.temperatureShift(level, abs) < 0, "Cold snap is colder");
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.blocksGrowth(
                    com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.COLD_SNAP, true, random), "Cold snap: outdoor crops stop");
            int greenhouse = 0;
            for (int i = 0; i < 200; i++) {
                if (!com.tranquoc.soulfellow.weather.ExtremeWeather.blocksGrowth(
                        com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.COLD_SNAP, false, random)) {
                    greenhouse++;
                }
            }
            helper.assertTrue(greenhouse > 50 && greenhouse < 150, "Greenhouse grows about half: " + greenhouse);
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.irrigationRadius() == 4, "Normal irrigation ±4");

            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.DROUGHT, 0, 0);
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.extraThirst(level, abs) > 0, "Drought: thirstier");
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.irrigationRadius() == 1, "Drought irrigation ±1");
            helper.assertFalse(com.tranquoc.soulfellow.weather.ExtremeWeather.blocksGrowth(
                    com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.DROUGHT, false, random), "Drought: greenhouse unaffected");

            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.TYPHOON, 0, 0);
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.gust(level).length() > 0, "Typhoon has gusts");
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.temperatureShift(level, abs) <= 0, "Typhoon never warms");
            helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.affects(level, abs)
                    == level.canSeeSky(abs.above()), "Typhoon affects only outdoors");
        } finally {
            com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(null, 0, 0);
        }
        helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.typhoonSeason(com.tranquoc.soulfellow.season.Season.SUMMER, 20)
                && com.tranquoc.soulfellow.weather.ExtremeWeather.typhoonSeason(com.tranquoc.soulfellow.season.Season.AUTUMN, 3)
                && !com.tranquoc.soulfellow.weather.ExtremeWeather.typhoonSeason(com.tranquoc.soulfellow.season.Season.SPRING, 20),
                "Typhoon season: late Summer - early Autumn");
        helper.assertTrue(com.tranquoc.soulfellow.weather.ExtremeWeather.deepWinter(com.tranquoc.soulfellow.season.Season.WINTER, 12)
                && !com.tranquoc.soulfellow.weather.ExtremeWeather.deepWinter(com.tranquoc.soulfellow.season.Season.WINTER, 2),
                "Cold snap: mid-winter only");
        helper.succeed();
    }

    // Hạn hán: Đất canh tác cách nước 3 ô vẫn ẩm khi bình thường, khô dần khi hạn (mixin FarmlandBlock.isNearWater).
    @GameTest
    public void droughtDriesFarmland(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(new BlockPos(4, 1, 1), Blocks.WATER);
        helper.setBlock(rel, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7));
        BlockPos pos = helper.absolutePos(rel);
        var random = net.minecraft.util.RandomSource.create(7L);
        level.getBlockState(pos).randomTick(level, pos, random);
        helper.assertTrue(helper.getBlockState(rel).getValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE) == 7,
                "Normal: water 3 blocks away keeps it wet");
        if (!level.isRainingAt(pos.above())) {
            try {
                com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.DROUGHT, 0, 0);
                level.getBlockState(pos).randomTick(level, pos, random);
            } finally {
                com.tranquoc.soulfellow.weather.ExtremeWeather.setOverride(null, 0, 0);
            }
            helper.assertTrue(helper.getBlockState(rel).getValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE) < 7,
                    "Drought: water 3 blocks away no longer reaches");
        }
        helper.succeed();
    }

    // Lũ: nước tràn lên bờ thấp cạnh mặt sông (cây trồng bị cuốn), lưu vị trí, rút đúng chỗ đã đặt.
    @GameTest
    public void floodOverflowsLowBankAndRecedes(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.WATER); // mặt sông
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.FARMLAND); // bờ thấp hơn mặt sông 0, cao hơn 1
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.WHEAT);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
        BlockPos bank = helper.absolutePos(new BlockPos(2, 2, 1));
        var weather = com.tranquoc.soulfellow.weather.ExtremeWeather.get(level.getServer());
        int before = weather.floodSize();
        helper.assertTrue(weather.floodAt(level, bank, false), "Low bank floods");
        helper.assertTrue(level.getBlockState(bank).is(Blocks.WATER), "Crop washed away, water placed");
        helper.assertTrue(weather.floodSize() == before + 1, "Flood position saved");
        helper.assertFalse(weather.floodAt(level, bank, false), "Same spot not flooded twice");
        helper.setBlock(new BlockPos(3, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 2, 1), Blocks.WATER); // nguồn nước tự sinh (luật nước vô hạn), không có trong sổ lũ
        weather.recede(level, Integer.MAX_VALUE);
        helper.assertTrue(level.getBlockState(bank).isAir(), "Floodwater recedes");
        helper.assertTrue(helper.getBlockState(new BlockPos(3, 2, 1)).isAir(), "Self-made source next to flood also drained");
        helper.assertTrue(helper.getBlockState(new BlockPos(1, 1, 1)).is(Blocks.WATER), "River surface untouched");
        helper.assertTrue(weather.floodSize() == 0, "Flood list emptied");
        helper.succeed();
    }

    // Bạn đồng hành khát: chọn Chai nước trước, khát lắm mới uống nước bẩn; uống xong hồi nước; nước bẩn đem nung.
    @GameTest
    public void companionDrinksWhenThirsty(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        var bag = companion.getBag();
        bag.clearContent();
        com.tranquoc.soulfellow.survival.CompanionSurvival.thirst(companion).setLevel(20);
        helper.assertTrue(com.tranquoc.soulfellow.survival.CompanionSurvival.drinkSlot(companion, false) < 0, "Not thirsty: no drink");
        bag.addItem(new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.DIRTY_WATER));
        com.tranquoc.soulfellow.survival.CompanionSurvival.thirst(companion).setLevel(12);
        helper.assertTrue(com.tranquoc.soulfellow.survival.CompanionSurvival.drinkSlot(companion, false) < 0,
                "Only dirty water and not very thirsty: wait");
        bag.addItem(net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,
                net.minecraft.world.item.alchemy.Potions.WATER));
        int slot = com.tranquoc.soulfellow.survival.CompanionSurvival.drinkSlot(companion, false);
        helper.assertTrue(slot >= 0 && bag.getItem(slot).is(Items.POTION), "Clean water first");
        com.tranquoc.soulfellow.survival.CompanionSurvival.onConsumed(companion, bag.getItem(slot));
        helper.assertTrue(com.tranquoc.soulfellow.survival.CompanionSurvival.thirst(companion).level() == 18, "Water +6, got " + com.tranquoc.soulfellow.survival.CompanionSurvival.thirst(companion).level());
        com.tranquoc.soulfellow.survival.CompanionSurvival.thirst(companion).setLevel(4);
        bag.removeItem(slot, 1);
        slot = com.tranquoc.soulfellow.survival.CompanionSurvival.drinkSlot(companion, false);
        helper.assertTrue(slot >= 0 && bag.getItem(slot).is(com.tranquoc.soulfellow.registry.ExtrasItems.DIRTY_WATER),
                "Very thirsty: dirty water will do");
        helper.assertTrue(companion.wantsForWork(new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.DIRTY_WATER)),
                "Picks up water bottles");
        helper.succeed();
    }

    // Thân nhiệt: gần Lửa trại / dung nham ấm hơn, gần băng lạnh hơn; giáp da giữ ấm; thân nhiệt đi dần về mức môi trường.
    @GameTest
    public void bodyTemperatureFollowsSurroundings(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(3, 1, 3));
        double plain = com.tranquoc.soulfellow.survival.Temperature.sourcesAround(level, center);
        helper.setBlock(new BlockPos(4, 1, 3), Blocks.CAMPFIRE);
        double warm = com.tranquoc.soulfellow.survival.Temperature.sourcesAround(level, center);
        helper.assertTrue(warm > plain + 3, "A lit Campfire warms, got " + plain + " -> " + warm);
        helper.setBlock(new BlockPos(4, 1, 3), Blocks.BLUE_ICE);
        double cold = com.tranquoc.soulfellow.survival.Temperature.sourcesAround(level, center);
        helper.assertTrue(cold < plain, "Blue Ice cools, got " + cold);

        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        helper.assertTrue(com.tranquoc.soulfellow.survival.Temperature.leatherPieces(player) == 2, "Counts leather pieces");

        var data = new com.tranquoc.soulfellow.survival.TemperatureData();
        int target = com.tranquoc.soulfellow.survival.Temperature.bodyTarget(-60.0);
        helper.assertTrue(target == -100, "Very cold surroundings aim at freezing, got " + target);
        for (int i = 0; i < 5; i++) {
            data.stepToward(target);
        }
        helper.assertTrue(data.body() < 0 && data.body() > -100, "Body cools gradually, got " + data.body());
        helper.succeed();
    }

    private static double feels(Player player) {
        var data = new com.tranquoc.soulfellow.survival.TemperatureData();
        return com.tranquoc.soulfellow.survival.Temperature.environment(player, data);
    }

    private static void paintBiome(GameTestHelper helper, String biome) {
        BlockPos a = helper.absolutePos(new BlockPos(-2, -2, -2));
        BlockPos b = helper.absolutePos(new BlockPos(9, 9, 9));
        var server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "fillbiome " + a.getX() + " " + a.getY() + " " + a.getZ() + " " + b.getX() + " " + b.getY() + " " + b.getZ() + " " + biome);
    }

    // Người chơi báo: ở Xavan, trong nhà, có Lửa trại và đuốc thì quá nhiệt mất máu. Lửa sưởi chỉ được làm ấm, không làm nóng thêm.
    @GameTest
    public void hearthsDoNotOverheatWarmHomes(GameTestHelper helper) {
        var T = com.tranquoc.soulfellow.survival.TemperatureData.HOT;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 5, 0), new BlockPos(6, 5, 6))) {
            helper.setBlock(pos, Blocks.OAK_PLANKS);
        }
        helper.setBlock(new BlockPos(4, 1, 3), Blocks.CAMPFIRE);
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.TORCH);
        helper.setBlock(new BlockPos(5, 1, 2), Blocks.LANTERN);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH));
        paintBiome(helper, "minecraft:savanna");
        double savanna = feels(player);
        paintBiome(helper, "minecraft:desert");
        double desert = feels(player);
        paintBiome(helper, "minecraft:snowy_plains");
        double snowy = feels(player);
        helper.setBlock(new BlockPos(4, 1, 3), Blocks.LAVA_CAULDRON);
        paintBiome(helper, "minecraft:desert");
        double lava = feels(player);
        helper.setBlock(new BlockPos(4, 1, 3), Blocks.AIR);
        paintBiome(helper, "minecraft:plains");
        helper.assertTrue(com.tranquoc.soulfellow.survival.Temperature.bodyTarget(savanna) < T, "Savanna home with a fire is fine, got " + savanna);
        helper.assertTrue(com.tranquoc.soulfellow.survival.Temperature.bodyTarget(desert) < 80 && desert > savanna, "Desert is hotter but harmless indoors, got " + desert);
        helper.assertTrue(snowy > -20, "The fire still warms a cold home, got " + snowy);
        helper.assertTrue(lava > desert + 5, "Lava is another matter, got " + lava);
        helper.succeed();
    }

    // Chống nóng: Nón lá, đồ vải, món lạnh.
    @GameTest
    public void hatClothAndIceKeepCool(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
        paintBiome(helper, "minecraft:desert");
        double bare = feels(player);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CLOTH_SHIRT));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CLOTH_TROUSERS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CLOTH_SHOES));
        double cloth = feels(player);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CONICAL_HAT));
        double hat = feels(player);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        double leather = feels(player);
        paintBiome(helper, "minecraft:plains");
        helper.assertTrue(Math.abs(bare - cloth - 9) < 0.01, "Three cloth pieces, got " + bare + " -> " + cloth);
        helper.assertTrue(hat < cloth, "The hat helps too, got " + hat);
        helper.assertTrue(leather > hat + 4, "Leather is worse than cloth in the heat, got " + leather);
        helper.assertTrue(com.tranquoc.soulfellow.survival.Temperature.felt(-30, 0, 0, 0, 20) == -30, "None of it chills you in the cold");
        helper.assertTrue(com.tranquoc.soulfellow.survival.Temperature.felt(30, 0, 0, 0, 50) == 0, "Never cooler than comfortable");

        var data = new com.tranquoc.soulfellow.survival.TemperatureData();
        data.setBody(60);
        com.tranquoc.soulfellow.survival.Temperature.onConsumed(data, new ItemStack(Items.BREAD));
        helper.assertTrue(data.body() == 60, "Bread does nothing");
        com.tranquoc.soulfellow.survival.Temperature.onConsumed(data, new ItemStack(Items.MELON_SLICE));
        helper.assertTrue(data.body() == 48 && !data.cooled(), "Melon cools a little, got " + data.body());
        com.tranquoc.soulfellow.survival.Temperature.onConsumed(data, net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER));
        helper.assertTrue(data.body() == 36, "So does clean water, got " + data.body());
        data.cool(50, 60);
        helper.assertTrue(data.body() == 0 && data.cooled(), "Stops at comfortable, got " + data.body());
        helper.succeed();
    }

    // Bạn đồng hành nóng thì tự mặc đồ mát vào ô còn trống, có giáp thì giữ giáp.
    @GameTest
    public void companionDressesForHeat(GameTestHelper helper) {
        SoulfellowEntity companion = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, new BlockPos(3, 1, 3));
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        companion.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        companion.getBag().addItem(new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CONICAL_HAT));
        companion.getBag().addItem(new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CLOTH_SHIRT));
        for (int i = 0; i < 90; i++) {
            com.tranquoc.soulfellow.survival.CompanionSurvival.temperature(companion).setBody(70);
            companion.tickCount++;
            com.tranquoc.soulfellow.survival.CompanionSurvival.tick(companion, helper.getLevel());
        }
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).is(com.tranquoc.soulfellow.registry.ExtrasItems.CONICAL_HAT), "Puts the hat on");
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "Keeps the armor");
        helper.succeed();
    }

    // Bảo hộ người mới: người chơi chưa có dữ liệu (thế giới cũ, mới) đều được cấp, không cóng, chết không mất; ngày cuối nới dần.
    @GameTest
    public void newcomerIsShieldedFromCold(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = false;
        var data = com.tranquoc.soulfellow.survival.Temperature.of(player);
        data.setNewcomerLeft(-1); // như dữ liệu người chơi lưu từ bản cũ
        data.setBody(-100);
        for (int i = 0; i < 40; i++) {
            player.tickCount++;
            com.tranquoc.soulfellow.survival.Temperature.tick(player);
        }
        helper.assertTrue(data.newcomerLeft() > 71000, "Granted on first tick, got " + data.newcomerLeft());
        helper.assertTrue(player.hasEffect(com.tranquoc.soulfellow.survival.Newcomer.EFFECT), "Shows the effect");
        helper.assertTrue(data.body() >= -45, "Never cold enough to hurt, got " + data.body());
        int left = data.newcomerLeft();
        player.removeAllEffects(); // uống sữa
        for (int i = 0; i < 20; i++) {
            com.tranquoc.soulfellow.survival.Temperature.tick(player);
        }
        helper.assertTrue(player.hasEffect(com.tranquoc.soulfellow.survival.Newcomer.EFFECT) && data.newcomerLeft() == left - 20,
                "Milk does not end it");
        data.setNewcomerLeft(1200);
        int late = com.tranquoc.soulfellow.survival.Newcomer.limit(data);
        helper.assertTrue(late > 50 && late < 90, "Last day lets the cold in but does not hurt, got " + late);
        data.setNewcomerLeft(1);
        com.tranquoc.soulfellow.survival.Temperature.tick(player);
        com.tranquoc.soulfellow.survival.Temperature.tick(player);
        helper.assertTrue(data.newcomerLeft() == 0 && !player.hasEffect(com.tranquoc.soulfellow.survival.Newcomer.EFFECT)
                && com.tranquoc.soulfellow.survival.Newcomer.limit(data) == 100, "Ends for good");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    // Cầm đuốc: đỡ lạnh, và lạnh đi chậm hơn.
    @GameTest
    public void heldTorchKeepsWarm(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.assertFalse(com.tranquoc.soulfellow.survival.Temperature.holdsWarmth(player), "Empty hands");
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH));
        helper.assertTrue(com.tranquoc.soulfellow.survival.Temperature.holdsWarmth(player), "Torch in the off hand");
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.STICK));
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.LANTERN));
        helper.assertTrue(com.tranquoc.soulfellow.survival.Temperature.holdsWarmth(player), "Lantern in the main hand");
        var bare = new com.tranquoc.soulfellow.survival.TemperatureData();
        var torch = new com.tranquoc.soulfellow.survival.TemperatureData();
        for (int i = 0; i < 12; i++) {
            bare.stepToward(-100, 1);
            torch.stepToward(-100, 3);
        }
        helper.assertTrue(torch.body() < 0 && torch.body() > bare.body() / 2, "Cools slower, got " + torch.body() + " vs " + bare.body());
        helper.succeed();
    }

    // Khát nước: việc làm đói cũng làm khát; khát thì không chạy nhanh; uống Chai nước / Chai nước bẩn / đồ ăn có nước
    // hồi nước; múc ở sông hồ ra Chai nước bẩn.
    @GameTest
    public void thirstDrainsAndDrinkingRefills(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        var thirst = com.tranquoc.soulfellow.survival.Thirst.of(player);
        helper.assertTrue(thirst.level() == 20, "Starts full, got " + thirst.level());
        for (int i = 0; i < 4; i++) {
            player.causeFoodExhaustion(4.0F);
            thirst.consumeExhaustion();
        }
        helper.assertTrue(thirst.level() < 20, "Exhaustion makes thirsty, got " + thirst.level());
        thirst.setLevel(4);
        helper.assertTrue(thirst.isLow(), "4 is low");
        thirst.setLevel(10);
        ItemStack water = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,
                net.minecraft.world.item.alchemy.Potions.WATER);
        com.tranquoc.soulfellow.survival.Thirst.onConsumed(player, water);
        helper.assertTrue(thirst.level() == 16, "Water bottle +6, got " + thirst.level());
        com.tranquoc.soulfellow.survival.Thirst.onConsumed(player, new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.DIRTY_WATER));
        helper.assertTrue(thirst.level() == 20, "Dirty water +4 (capped), got " + thirst.level());
        helper.assertTrue(com.tranquoc.soulfellow.survival.Thirst.hydration(new ItemStack(Items.MUSHROOM_STEW)) == 4
                && com.tranquoc.soulfellow.survival.Thirst.hydration(new ItemStack(Items.MELON_SLICE)) == 2
                && com.tranquoc.soulfellow.survival.Thirst.hydration(new ItemStack(Items.BREAD)) == 0, "Food hydration from tags");
        helper.assertTrue(com.tranquoc.soulfellow.survival.Thirst.hydration(new ItemStack(Items.APPLE)) == 2
                && com.tranquoc.soulfellow.survival.Thirst.hydration(new ItemStack(Items.GLOW_BERRIES)) == 1, "Fruits refill thirst");
        // Nhãn chung c:foods/fruit phải nằm trong nhãn hồi khát, để quả của mod khác cũng được tính.
        for (var fruit : net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagOrEmpty(net.minecraft.tags.TagKey.create(
                net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "foods/fruit")))) {
            helper.assertTrue(fruit.is(com.tranquoc.soulfellow.survival.Thirst.HYDRATION_LOW), "Fruit counts: " + fruit);
        }
        thirst.setLevel(10);
        player.getFoodData().setFoodLevel(20);
        helper.assertTrue(new ItemStack(Items.MELON_SLICE).get(net.minecraft.core.component.DataComponents.CONSUMABLE)
                .canConsume(player, new ItemStack(Items.MELON_SLICE)), "Full but thirsty: can still eat a Melon Slice");
        thirst.setLevel(20);
        helper.assertTrue(!new ItemStack(Items.MELON_SLICE).get(net.minecraft.core.component.DataComponents.CONSUMABLE)
                .canConsume(player, new ItemStack(Items.MELON_SLICE)), "Full and not thirsty: cannot eat");
        helper.assertTrue(com.tranquoc.soulfellow.survival.Thirst.dirtyBottle().is(com.tranquoc.soulfellow.registry.ExtrasItems.DIRTY_WATER),
                "River water fills a Dirty Water Bottle");
        helper.succeed();
    }

    // Mùa: Đông lạnh đi (vùng ôn đới có tuyết), Hạ ấm lên; sang Xuân tuyết, băng do mùa Đông tan; mưa nắng nhân theo mùa;
    // màu lá Thu ngả cam.
    @GameTest
    public void seasonsChangeClimate(GameTestHelper helper) {
        var autumn = com.tranquoc.soulfellow.season.Season.AUTUMN;
        var summer = com.tranquoc.soulfellow.season.Season.SUMMER;
        helper.assertTrue(com.tranquoc.soulfellow.season.SeasonClimate.rainDelay(summer) > 1.0
                && com.tranquoc.soulfellow.season.SeasonClimate.thunderDelay(summer) < 1.0, "Summer: long dry spells, more storms");
        helper.assertTrue(com.tranquoc.soulfellow.season.SeasonClimate.rainDuration(com.tranquoc.soulfellow.season.Season.SPRING) > 1.0,
                "Spring: longer rain");
        int orange = com.tranquoc.soulfellow.season.SeasonClimate.mix(0xFF48B518, 0xD4782A, 0.55F);
        helper.assertTrue(((orange >> 16) & 0xFF) > ((orange >> 8) & 0xFF) - 40 && (orange >>> 24) == 0xFF,
                "Autumn leaves turn orange, alpha kept: " + Integer.toHexString(orange));
        helper.assertTrue(com.tranquoc.soulfellow.season.SeasonClimate.temperatureOffset(autumn) < 0, "Autumn is cooler");
        var level = helper.getLevel();
        BlockPos rel = new BlockPos(1, 1, 1);
        BlockPos abs = helper.absolutePos(rel);
        var biome = level.getBiome(abs).value();
        int sea = level.getSeaLevel();
        try {
            if (biome.getBaseTemperature() > 0.3F && biome.getBaseTemperature() < 0.85F) { // quần xã ôn đới (Đồng bằng...)
                com.tranquoc.soulfellow.season.SeasonClimate.setOverride(com.tranquoc.soulfellow.season.Season.WINTER);
                helper.assertTrue(!biome.warmEnoughToRain(abs, sea), "Winter: snow instead of rain");
                helper.assertTrue(com.tranquoc.soulfellow.season.SeasonClimate.warmWithoutSeason(biome, abs, sea),
                        "Without the season the biome is still warm");
                com.tranquoc.soulfellow.season.SeasonClimate.setOverride(com.tranquoc.soulfellow.season.Season.SPRING);
                helper.assertTrue(biome.warmEnoughToRain(abs, sea), "Spring: rain again");
                helper.setBlock(rel, Blocks.ICE);
                helper.setBlock(rel.above(), Blocks.SNOW);
                com.tranquoc.soulfellow.season.SeasonClimate.meltAt(level, abs.above(), abs);
                helper.assertBlockPresent(Blocks.AIR, rel.above());
                helper.assertBlockPresent(Blocks.WATER, rel);
                // Nước ruộng lộ trời sẽ đóng băng; có đèn sát bên thì không.
                BlockPos waterRel = new BlockPos(3, 1, 3);
                helper.setBlock(waterRel, Blocks.WATER);
                var frost = com.tranquoc.soulfellow.season.SeasonClimate.farmFrost(level, helper.absolutePos(waterRel), 0, 0, 0);
                helper.assertTrue(frost == com.tranquoc.soulfellow.season.SeasonClimate.Frost.AT_RISK, "Open water will freeze, got " + frost);
                helper.setBlock(waterRel.east(), Blocks.GLOWSTONE);
                helper.runAfterDelay(5, () -> {
                    var lit = com.tranquoc.soulfellow.season.SeasonClimate.farmFrost(level, helper.absolutePos(waterRel), 0, 0, 0);
                    helper.assertTrue(lit == com.tranquoc.soulfellow.season.SeasonClimate.Frost.NONE, "A light keeps it open, got " + lit);
                    helper.succeed();
                });
                return;
            }
        } finally {
            com.tranquoc.soulfellow.season.SeasonClimate.setOverride(null);
        }
        helper.succeed();
    }

    // Vàng thô cũng đem nung (sau Đồng, Sắt) và chừa 1 chồng chưa ép để nung.
    @GameTest
    public void rawGoldGetsSmelted(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        var level = helper.getLevel();
        var bag = companion.getBag();
        bag.clearContent();
        bag.addItem(new ItemStack(Items.CRAFTING_TABLE));
        bag.addItem(new ItemStack(Items.FURNACE));
        bag.addItem(new ItemStack(Items.COAL, 4));
        bag.addItem(new ItemStack(Items.RAW_GOLD, 40));
        com.tranquoc.soulfellow.entity.CompanionProgression.packIngots(companion, level);
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.RAW_GOLD)) == 40,
                "Raw gold under a stack stays unpacked for smelting");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.canSmeltNow(companion), "Raw gold is smeltable");
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(rel, Blocks.FURNACE);
        var furnace = (net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity) level.getBlockEntity(helper.absolutePos(rel));
        com.tranquoc.soulfellow.entity.CompanionProgression.loadFurnace(companion, level, furnace);
        helper.assertTrue(furnace.getItem(0).is(Items.RAW_GOLD) && !furnace.getItem(1).isEmpty(),
                "Loads raw gold with fuel, got " + furnace.getItem(0) + " / " + furnace.getItem(1));
        helper.succeed();
    }

    // Mọi loại quặng nhiều đều ép thành khối: quặng thô chừa 1 chồng để nung, Kim cương chừa cho đồ kim cương,
    // Ngọc lục bảo ép hết; quặng thô nung còn ít thì tách khối ra.
    @GameTest
    public void allOresPackIntoBlocks(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        var level = helper.getLevel();
        var bag = companion.getBag();
        bag.clearContent();
        bag.addItem(new ItemStack(Items.CRAFTING_TABLE));
        bag.addItem(new ItemStack(Items.RAW_COPPER, 64));
        bag.addItem(new ItemStack(Items.RAW_COPPER, 64));
        bag.addItem(new ItemStack(Items.RAW_COPPER, 19));
        bag.addItem(new ItemStack(Items.DIAMOND, 20));
        bag.addItem(new ItemStack(Items.EMERALD, 10));
        com.tranquoc.soulfellow.entity.CompanionProgression.packIngots(companion, level);
        int rawBlocks = com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.RAW_COPPER_BLOCK));
        int raw = com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.RAW_COPPER));
        helper.assertTrue(rawBlocks == 8 && raw == 75, "147 raw copper: keeps a stack, packs the rest, got " + rawBlocks + " blocks, " + raw);
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.DIAMOND_BLOCK)) == 1
                && com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.DIAMOND)) == 11,
                "Keeps 8 diamonds for diamond tools");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.EMERALD_BLOCK)) == 1
                && com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.EMERALD)) == 1, "Emeralds packed");
        com.tranquoc.soulfellow.entity.CompanionCrafting.take(bag, st -> st.is(Items.RAW_COPPER), 70); // nung gần hết
        com.tranquoc.soulfellow.entity.CompanionProgression.packIngots(companion, level);
        raw = com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.RAW_COPPER));
        helper.assertTrue(raw >= 16, "Low on raw copper: unpacks blocks to keep smelting, got " + raw);
        helper.succeed();
    }

    // Quặng quý: chỉ đào khi có cuốc đúng loại (Kim cương cần cuốc sắt, Lưu ly cuốc đá là được).
    @GameTest
    public void valuableOresNeedTheRightPickaxe(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var diamond = Blocks.DIAMOND_ORE.defaultBlockState();
        var lapis = Blocks.DEEPSLATE_LAPIS_ORE.defaultBlockState();
        helper.assertTrue(!com.tranquoc.soulfellow.entity.CompanionProgression.canHarvest(companion, diamond), "Stone pickaxe: no diamonds");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.canHarvest(companion, lapis), "Stone pickaxe: lapis is fine");
        companion.getBag().addItem(new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.canHarvest(companion, diamond), "Iron pickaxe in the bag: diamonds");
        helper.succeed();
    }

    // Thỏi dư ép thành Khối (chừa đủ thỏi cho đồ còn thiếu), thiếu thì tách ra; túi đầy thì không làm đồ (khỏi rơi đồ
    // rồi làm lại mãi, như từng làm 6 cái Khiên).
    @GameTest
    public void ingotsPackIntoBlocksAndFullBagSkipsCrafting(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        var level = helper.getLevel();
        var bag = companion.getBag();
        bag.clearContent();
        bag.addItem(new ItemStack(Items.CRAFTING_TABLE));
        bag.addItem(new ItemStack(Items.IRON_INGOT, 44));
        com.tranquoc.soulfellow.entity.CompanionProgression.packIngots(companion, level);
        int blocks = com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.IRON_BLOCK));
        int ingots = com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.IRON_INGOT));
        helper.assertTrue(blocks == 3 && ingots == 17, "Keeps 17 ingots for gear, packs the rest: " + blocks + " blocks, " + ingots + " ingots");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.ironStock(companion) == 44, "Blocks still count as iron");
        com.tranquoc.soulfellow.entity.CompanionProgression.unpack(companion, level, Items.IRON_INGOT, 30);
        ingots = com.tranquoc.soulfellow.entity.CompanionCrafting.count(bag, st -> st.is(Items.IRON_INGOT));
        helper.assertTrue(ingots == 35, "Unpacks blocks until 30 ingots, got " + ingots);

        bag.clearContent();
        bag.addItem(new ItemStack(Items.CRAFTING_TABLE));
        bag.addItem(new ItemStack(Items.OAK_PLANKS, 64));
        bag.addItem(new ItemStack(Items.IRON_INGOT, 64));
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).isEmpty()) {
                bag.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            }
        }
        companion.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        ItemStack made = com.tranquoc.soulfellow.entity.CompanionProgression.craftNext(companion, level);
        helper.assertTrue(!made.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS),
                "Full bag: no Shield crafted to drop on the ground, got " + made);
        helper.succeed();
    }

    // Đống quặng thô lớn: muốn thêm Than cho đủ nung hết; hết sạch nhiên liệu thì xin chủ; có chút Than là nung được ngay.
    // Thiếu món gì mà việc đó không tìm thấy gì quanh đây thì biết xin món đó.
    @GameTest
    public void companionAsksForWhatIsMissing(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity companion = ownedCompanion(helper, owner);
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.getBag().addItem(new ItemStack(Items.FURNACE));
        companion.getBag().addItem(new ItemStack(Items.RAW_COPPER, 64));
        companion.getBag().addItem(new ItemStack(Items.RAW_COPPER, 64));
        companion.getBag().addItem(new ItemStack(Items.COAL, 16));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.wantsCoal(companion),
                "16 Coal is not enough for 128 raw ore");
        companion.getBag().clearContent();
        companion.getBag().addItem(new ItemStack(Items.FURNACE));
        companion.getBag().addItem(new ItemStack(Items.RAW_COPPER, 40));
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.outOfFuel(companion), "No fuel at all: asks the owner");
        helper.assertTrue(!com.tranquoc.soulfellow.entity.CompanionProgression.canSmeltNow(companion), "Cannot smelt without fuel");
        var need = com.tranquoc.soulfellow.entity.CompanionProgression.missing(companion,
                com.tranquoc.soulfellow.entity.CompanionProgression.Job.NONE);
        helper.assertTrue(need != null && need.key().equals("fuel") && need.amount() == 40, "Asks for fuel for 40 ore, got " + need);
        companion.getBag().addItem(new ItemStack(Items.COAL, 2));
        helper.assertTrue(!com.tranquoc.soulfellow.entity.CompanionProgression.outOfFuel(companion), "Has Coal now");
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.canSmeltNow(companion), "Smelts what the Coal covers");
        companion.getBag().clearContent();
        companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        var wood = com.tranquoc.soulfellow.entity.CompanionProgression.missing(companion,
                com.tranquoc.soulfellow.entity.CompanionProgression.Job.WOOD);
        helper.assertTrue(wood != null && wood.key().equals("wood") && wood.amount() > 0, "No tree around: asks for wood, got " + wood);
        helper.assertTrue(com.tranquoc.soulfellow.entity.CompanionProgression.missing(companion,
                com.tranquoc.soulfellow.entity.CompanionProgression.Job.NONE) == null, "Nothing blocked: asks nothing");
        helper.succeed();
    }

    // Nung nhanh: Lò nung của bạn đồng hành 2 tick một món, của người chơi 4 tick; Lò hun khói nhanh gấp đôi Lò nung;
    // 1 Than vẫn chỉ nung 8 món.
    @GameTest(maxTicks = 80)
    public void companionFurnaceSmeltsFaster(GameTestHelper helper) {
        BlockPos fast = new BlockPos(1, 1, 1);
        BlockPos normal = new BlockPos(4, 1, 1);
        BlockPos smoker = new BlockPos(1, 1, 4);
        helper.setBlock(fast, Blocks.FURNACE);
        helper.setBlock(normal, Blocks.FURNACE);
        helper.setBlock(smoker, Blocks.SMOKER);
        for (BlockPos p : new BlockPos[]{fast, normal, smoker}) {
            var furnace = (net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(p));
            furnace.setItem(0, new ItemStack(p == smoker ? Items.BEEF : Items.RAW_IRON, 12));
            furnace.setItem(1, new ItemStack(Items.COAL, 1));
        }
        com.tranquoc.soulfellow.ai.CompanionSmelting.mark(helper.getLevel(), helper.absolutePos(fast), Long.MAX_VALUE);
        helper.runAfterDelay(12, () -> {
            int ca = output(helper, fast);
            int cb = output(helper, normal);
            int cs = output(helper, smoker);
            helper.assertTrue(ca >= 4, "Companion Furnace: about 1 ingot per 2 ticks, got " + ca);
            helper.assertTrue(cb >= 2 && cb < ca, "Player Furnace: about half as fast, got " + cb + " vs " + ca);
            helper.assertTrue(cs > cb, "Player Smoker beats player Furnace, got " + cs + " vs " + cb);
        });
        helper.runAfterDelay(70, () -> {
            helper.assertTrue(output(helper, fast) == 8, "One Coal still smelts 8, got " + output(helper, fast));
            helper.assertTrue(output(helper, normal) == 8, "Player: one Coal smelts 8, got " + output(helper, normal));
            helper.assertTrue(output(helper, smoker) == 8, "Smoker: one Coal cooks 8, got " + output(helper, smoker));
            helper.succeed();
        });
    }

    private static int output(GameTestHelper helper, BlockPos rel) {
        var furnace = (net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(rel));
        return furnace.getItem(2).getCount();
    }

    // Khối nghề: chỉ mẻ bạn đồng hành bỏ vào mới nhanh; người chơi đổi đồ khác vào thì về tốc độ thường.
    @GameTest
    public void jobFurnaceFastOnlyForCompanionBatch(GameTestHelper helper) {
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(rel, Blocks.SMOKER);
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(rel);
        var smoker = (net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity) level.getBlockEntity(pos);
        smoker.setItem(0, new ItemStack(Items.BEEF, 4));
        helper.assertTrue(!com.tranquoc.soulfellow.ai.CompanionSmelting.isCompanionSmelting(level, pos, smoker), "Player's own batch: normal speed");
        com.tranquoc.soulfellow.ai.CompanionSmelting.markBatch(level, pos, Items.BEEF);
        helper.assertTrue(com.tranquoc.soulfellow.ai.CompanionSmelting.isCompanionSmelting(level, pos, smoker), "Companion's batch: fast");
        smoker.setItem(0, new ItemStack(Items.PORKCHOP, 4)); // người chơi đổi đồ khác vào
        helper.assertTrue(!com.tranquoc.soulfellow.ai.CompanionSmelting.isCompanionSmelting(level, pos, smoker), "Swapped: normal speed");
        com.tranquoc.soulfellow.ai.CompanionSmelting.markBatch(level, pos, Items.PORKCHOP);
        smoker.setItem(0, ItemStack.EMPTY);
        helper.assertTrue(!com.tranquoc.soulfellow.ai.CompanionSmelting.isCompanionSmelting(level, pos, smoker), "Batch done: normal speed");
        smoker.setItem(0, new ItemStack(Items.PORKCHOP, 4));
        helper.assertTrue(!com.tranquoc.soulfellow.ai.CompanionSmelting.isCompanionSmelting(level, pos, smoker), "Next player batch stays normal");
        helper.succeed();
    }

    // ---------- Trimlight (trang trí giáp): chỉ chạy đủ khi có cài mod ----------

    private static ItemStack trimmed(GameTestHelper helper, net.minecraft.world.item.Item item, String pattern) {
        var registries = helper.getLevel().registryAccess();
        ItemStack stack = new ItemStack(item);
        stack.set(net.minecraft.core.component.DataComponents.TRIM, new net.minecraft.world.item.equipment.trim.ArmorTrim(
                registries.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(net.minecraft.world.item.equipment.trim.TrimMaterials.IRON),
                registries.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(net.minecraft.resources.ResourceKey.create(
                        Registries.TRIM_PATTERN, net.minecraft.resources.Identifier.withDefaultNamespace(pattern)))));
        return stack;
    }

    private static void wearTrim(GameTestHelper helper, SoulfellowEntity c, String pattern) {
        c.setItemSlot(EquipmentSlot.HEAD, trimmed(helper, Items.IRON_HELMET, pattern));
        c.setItemSlot(EquipmentSlot.CHEST, trimmed(helper, Items.IRON_CHESTPLATE, pattern));
        c.setItemSlot(EquipmentSlot.LEGS, trimmed(helper, Items.IRON_LEGGINGS, pattern));
        c.setItemSlot(EquipmentSlot.FEET, trimmed(helper, Items.IRON_BOOTS, pattern));
    }

    private static boolean noTrimlight(GameTestHelper helper) {
        if (com.tranquoc.soulfellow.compat.TrimlightCompat.available()) {
            return false;
        }
        helper.assertFalse(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("trimlight"), "Trimlight is installed but not connected");
        helper.succeed();
        return true;
    }

    // Xoắn ốc: tự nhảy lần hai sát đất. Làn gió: tự lượn. Rơi cao đều không mất máu; không trang trí thì mất.
    private void fallsWithTrim(GameTestHelper helper, String pattern, boolean soft) {
        if (noTrimlight(helper)) {
            return;
        }
        helper.setBlock(1, 0, 1, Blocks.STONE);
        SoulfellowEntity c = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        wearTrim(helper, c, pattern);
        helper.assertTrue(com.tranquoc.soulfellow.compat.TrimlightCompat.landsSoftly(c) == soft, pattern + ": soft landing " + soft);
        helper.assertTrue((com.tranquoc.soulfellow.ai.FallSafety.damageOnto(c, Blocks.STONE.defaultBlockState(), 14.0) == 0) == soft, pattern + ": predicted fall damage");
        c.setHealth(c.getMaxHealth());
        for (int y = 1; y < 18; y++) { // bỏ trần của khung bài thử
            for (int x = 0; x < 3; x++) {
                for (int z = 0; z < 3; z++) {
                    helper.setBlock(x, y, z, Blocks.AIR);
                }
            }
        }
        BlockPos high = helper.absolutePos(new BlockPos(1, 15, 1));
        c.snapTo(high.getX() + 0.5, high.getY(), high.getZ() + 0.5, 0.0F, 0.0F);
        c.setOnGround(false);
        helper.succeedWhen(() -> {
            helper.assertTrue(c.onGround() && c.getY() < high.getY() - 10, "Still falling at " + c.getY());
            helper.assertTrue((c.getHealth() >= c.getMaxHealth()) == soft, pattern + ": health after landing " + c.getHealth());
        });
    }

    @GameTest(maxTicks = 200)
    public void spireTrimDoubleJumpsOnFall(GameTestHelper helper) {
        fallsWithTrim(helper, "spire", true);
    }

    @GameTest(maxTicks = 300)
    public void flowTrimGlidesOnFall(GameTestHelper helper) {
        fallsWithTrim(helper, "flow", true);
    }

    @GameTest(maxTicks = 200)
    public void otherTrimStillTakesFallDamage(GameTestHelper helper) {
        fallsWithTrim(helper, "rib", false);
    }

    @GameTest
    public void prefersMatchingTrims(GameTestHelper helper) {
        if (noTrimlight(helper)) {
            return;
        }
        helper.setBlock(1, 0, 1, Blocks.STONE);
        SoulfellowEntity c = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        wearTrim(helper, c, "tide");
        ItemStack plain = new ItemStack(Items.IRON_CHESTPLATE);
        c.setItemSlot(EquipmentSlot.CHEST, plain);
        c.getBag().setItem(0, trimmed(helper, Items.IRON_CHESTPLATE, "eye"));
        c.getBag().setItem(1, trimmed(helper, Items.IRON_CHESTPLATE, "tide"));
        c.autoEquip(false);
        var trim = c.getItemBySlot(EquipmentSlot.CHEST).get(net.minecraft.core.component.DataComponents.TRIM);
        helper.assertTrue(trim != null && trim.pattern().is(net.minecraft.world.item.equipment.trim.TrimPatterns.TIDE), "Completes the Tide set");
        c.getBag().clearContent();
        c.getBag().setItem(0, new ItemStack(Items.IRON_CHESTPLATE));
        c.autoEquip(false);
        helper.assertTrue(c.getItemBySlot(EquipmentSlot.CHEST).has(net.minecraft.core.component.DataComponents.TRIM), "Keeps the trimmed one");
        ItemStack enchanted = new ItemStack(Items.IRON_CHESTPLATE);
        enchanted.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 4);
        c.getBag().clearContent();
        c.getBag().setItem(0, enchanted);
        c.autoEquip(false);
        helper.assertTrue(c.getItemBySlot(EquipmentSlot.CHEST).isEnchanted(), "Enchantments still win over trims");
        wearTrim(helper, c, "tide");
        c.getBag().clearContent();
        c.getBag().setItem(0, new ItemStack(Items.DIAMOND_HELMET));
        c.getBag().setItem(1, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.autoEquip(false);
        helper.assertTrue(c.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE) && c.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET),
                "Better armor still wins over trims");
        helper.succeed();
    }

    @GameTest
    public void shaperTrimReachesAndMinesMore(GameTestHelper helper) {
        if (noTrimlight(helper)) {
            return;
        }
        SoulfellowEntity c = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 1, 1, 1);
        BlockPos far = BlockPos.containing(c.getEyePosition().add(0.0, 5.7, 0.0)); // xa hơn tầm với thường 4,5 khối
        helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.canReachToPlace(c, far), "Out of normal reach");
        wearTrim(helper, c, "shaper");
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.canReachToPlace(c, far), "Shaper reaches 2 blocks further");
        helper.assertTrue(Math.abs(com.tranquoc.soulfellow.compat.TrimlightCompat.miningFactor(c) - 1.06F) < 1.0E-4F, "Shaper mines 6% faster");
        wearTrim(helper, c, "wayfinder");
        helper.assertTrue(Math.abs(com.tranquoc.soulfellow.compat.TrimlightCompat.hungerFactor(c) - 0.7F) < 1.0E-4F, "Wayfinder: 30% less hunger on the move");
        helper.succeed();
    }

    // Đụn cát: com được lệnh đứng đợi trên cát thì tự vùi mình. Người chủ: com mặc thì chia đồ ăn cho chủ.
    // Khả năng hiện trên màn hình (Bờ biển, Con mắt...): com mặc, chủ đứng gần được nhờ; người lạ thì không.
    @GameTest(maxTicks = 120)
    public void trimsHelpTheOwner(GameTestHelper helper) {
        if (noTrimlight(helper)) {
            return;
        }
        var owner = helper.makeMockServerPlayerInLevel();
        var stranger = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        owner.snapTo(c.getX() + 1.0, c.getY(), c.getZ(), 0.0F, 0.0F);
        stranger.snapTo(c.getX() + 1.0, c.getY(), c.getZ(), 0.0F, 0.0F);
        try {
            Class<?> kinds = Class.forName("com.tranquoc.trimlight.TrimKind");
            var shared = Class.forName("com.tranquoc.trimlight.TrimCompanions").getMethod("shared", net.minecraft.world.entity.player.Player.class, kinds);
            wearTrim(helper, c, "eye");
            helper.assertValueEqual((int) shared.invoke(null, owner, kinds.getField("EYE").get(null)), 4, "Owner shares the Eye set");
            helper.assertValueEqual((int) shared.invoke(null, stranger, kinds.getField("EYE").get(null)), 0, "Strangers do not");
            wearTrim(helper, c, "host");
            var perks = Class.forName("com.tranquoc.trimlight.TrimPerks");
            var ally = perks.getMethod("isAlly", net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.entity.LivingEntity.class);
            helper.assertTrue((boolean) ally.invoke(null, c, owner) && !(boolean) ally.invoke(null, c, stranger), "Host companion helps its owner only");
            owner.getFoodData().setFoodLevel(10);
            perks.getMethod("shareMeal", net.minecraft.world.entity.LivingEntity.class, ItemStack.class).invoke(null, c, new ItemStack(Items.COOKED_BEEF));
            helper.assertValueEqual(owner.getFoodData().getFoodLevel(), 14, "Owner gets half of the meal");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        for (int x = 0; x < 4; x++) {
            for (int z = 0; z < 4; z++) {
                helper.setBlock(x, 0, z, Blocks.SAND.defaultBlockState());
            }
        }
        wearTrim(helper, c, "dune");
        c.setCommand(com.tranquoc.soulfellow.control.Command.STAY);
        helper.succeedWhen(() -> helper.assertTrue(c.getVisibilityPercent(helper.getLevel(), null) == 0.0, "Waits buried in the sand"));
    }

    // Chạy nhanh theo chủ phải được tính là đang chạy (tốn đói bằng 25% người chơi, tích điện bộ trang trí Bu lông).
    @GameTest(maxTicks = 100)
    public void runningOnFootIsNoticed(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            helper.setBlock(x, 0, 1, Blocks.STONE);
        }
        SoulfellowEntity c = helper.spawnWithNoFreeWill(ModEntities.SOULFELLOW, 0, 1, 1);
        BlockPos end = helper.absolutePos(new BlockPos(7, 1, 1));
        helper.onEachTick(() -> c.getMoveControl().setWantedPosition(end.getX() + 0.5, end.getY(), end.getZ() + 0.5, 1.35));
        helper.succeedWhen(() -> {
            helper.assertTrue(c.getX() > end.getX() - 0.5, "Ran to the end");
            float used = c.getHunger().getExhaustionLevel(); // 6-7 khối, người chơi tốn khoảng 0,65; tính cách đổi được chút ít
            helper.assertTrue(used > 0.06F && used < 0.33F, "Running costs about 25% of a player's hunger, got " + used);
        });
    }

    // ---------- Vạc thuốc, Thợ thuộc da, Đồ tể ----------

    private static ItemStack potion(net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion) {
        return net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, potion);
    }

    private static void useOn(GameTestHelper helper, Player player, BlockPos pos, ItemStack stack) {
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        if (net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(player, helper.getLevel(), hand, hit)
                == net.minecraft.world.InteractionResult.PASS) {
            helper.getLevel().getBlockState(pos).useItemOn(stack, helper.getLevel(), player, hand, hit);
        }
    }

    @GameTest
    public void potionCauldronTipsArrows(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var poison = net.minecraft.world.item.alchemy.Potions.POISON;
        var cauldron = com.tranquoc.soulfellow.registry.ModBlocks.POTION_CAULDRON;
        useOn(helper, player, pos, potion(net.minecraft.world.item.alchemy.Potions.AWKWARD));
        helper.assertTrue(level.getBlockState(pos).is(Blocks.CAULDRON), "Awkward Potion has no effect to give");
        for (int i = 1; i <= 3; i++) {
            useOn(helper, player, pos, potion(poison));
            helper.assertTrue(com.tranquoc.soulfellow.block.PotionCauldronBlock.levelOf(level.getBlockState(pos)) == i, "Bottle " + i);
            helper.assertTrue(player.getItemInHand(hand).is(Items.GLASS_BOTTLE), "Empty bottle back");
        }
        useOn(helper, player, pos, potion(poison));
        helper.assertTrue(player.getItemInHand(hand).is(Items.POTION), "Full: keeps the potion");
        useOn(helper, player, pos, new ItemStack(Items.GLASS_BOTTLE));
        helper.assertTrue(player.getItemInHand(hand).get(net.minecraft.core.component.DataComponents.POTION_CONTENTS).is(poison), "Takes the potion back");
        useOn(helper, player, pos, potion(net.minecraft.world.item.alchemy.Potions.SLOWNESS));
        helper.assertTrue(player.getItemInHand(hand).is(Items.POTION)
                && com.tranquoc.soulfellow.block.PotionCauldronBlock.levelOf(level.getBlockState(pos)) == 2, "Different potions do not mix");
        useOn(helper, player, pos, potion(poison));
        var saved = level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess());
        var loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        helper.assertTrue(((com.tranquoc.soulfellow.block.PotionCauldronBlockEntity) loaded).getContents().is(poison), "Potion survives a reload");
        player.getInventory().clearContent();
        useOn(helper, player, pos, new ItemStack(Items.ARROW, 20)); // 2 nấc
        ItemStack tipped = player.getItemInHand(hand);
        helper.assertTrue(tipped.is(Items.TIPPED_ARROW) && tipped.getCount() == 20
                && tipped.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS).is(poison), "20 poison arrows, got " + tipped);
        helper.assertTrue(level.getBlockState(pos).is(cauldron)
                && com.tranquoc.soulfellow.block.PotionCauldronBlock.levelOf(level.getBlockState(pos)) == 1, "20 arrows use 2 levels");
        player.getInventory().clearContent();
        useOn(helper, player, pos, new ItemStack(Items.ARROW, 64));
        helper.assertTrue(player.getItemInHand(hand).is(Items.ARROW) && player.getItemInHand(hand).getCount() == 48
                && player.getInventory().countItem(Items.TIPPED_ARROW) == 16, "One level tips 16 of 64");
        helper.assertTrue(level.getBlockState(pos).is(Blocks.CAULDRON), "Empty again");
        helper.succeed();
    }

    @GameTest
    public void smokerAndCauldronJobs(GameTestHelper helper) {
        var none = com.tranquoc.soulfellow.entity.CompanionProfession.NONE;
        var cook = com.tranquoc.soulfellow.entity.CompanionProfession.COOK;
        var butcher = com.tranquoc.soulfellow.entity.CompanionProfession.BUTCHER;
        var tanner = com.tranquoc.soulfellow.entity.CompanionProfession.TANNER;
        helper.assertTrue(butcher.isJobBlock(Blocks.SMOKER.defaultBlockState()) && cook.isJobBlock(Blocks.SMOKER.defaultBlockState()), "Smoker is shared");
        helper.assertTrue(tanner.isJobBlock(Blocks.WATER_CAULDRON.defaultBlockState())
                && tanner.isJobBlock(com.tranquoc.soulfellow.registry.ModBlocks.POTION_CAULDRON.defaultBlockState()), "Filling the cauldron keeps the job");
        for (var e : java.util.Map.of("làm đồ tể", com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_BUTCHER,
                "làm thợ thuộc da đi", com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_TANNER,
                "làm thợ làm tên", com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_FLETCHER,
                "làm đầu bếp", com.tranquoc.soulfellow.command.ChatCommands.Intent.JOB_COOK).entrySet()) {
            helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(e.getKey())) == e.getValue(),
                    "Chat: " + e.getValue());
        }
        for (String lang : new String[]{"vi_vn", "en_us"}) {
            var json = readLang(lang);
            for (var p : com.tranquoc.soulfellow.entity.CompanionProfession.values()) {
                if (p != none) {
                    helper.assertTrue(json.has("soulfellow.profession." + p.key()) && json.has("soulfellow.job.claim." + p.key())
                            && json.has("soulfellow.job.assign." + p.key()), lang + " " + p);
                }
            }
        }
        helper.succeed();
    }

    // Nhà có 2 Lò xông khói: người đầu làm Đầu bếp, người sau làm Đồ tể.
    @GameTest(maxTicks = 260)
    public void secondSmokerMakesAButcher(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = helper.makeMockServerPlayerInLevel();
        SoulfellowEntity a = ownedCompanion(helper, owner);
        SoulfellowEntity b = ownedCompanion(helper, owner);
        BlockPos o = a.blockPosition();
        level.setBlockAndUpdate(o.offset(2, 0, 0), Blocks.SMOKER.defaultBlockState());
        level.setBlockAndUpdate(o.offset(2, 0, 2), Blocks.SMOKER.defaultBlockState());
        a.setHome(net.minecraft.core.GlobalPos.of(level.dimension(), o));
        b.setHome(net.minecraft.core.GlobalPos.of(level.dimension(), o));
        helper.onEachTick(() -> {
            owner.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 1.5);
            com.tranquoc.soulfellow.ai.CompanionJobGoal.tickClaim(a, level);
            com.tranquoc.soulfellow.ai.CompanionJobGoal.tickClaim(b, level);
        });
        helper.succeedWhen(() -> {
            var jobs = java.util.Set.of(a.getProfession().key() + "1", b.getProfession().key() + "2");
            helper.assertTrue(a.getProfession() != b.getProfession()
                    && java.util.Set.of(com.tranquoc.soulfellow.entity.CompanionProfession.COOK, com.tranquoc.soulfellow.entity.CompanionProfession.BUTCHER)
                    .containsAll(java.util.List.of(a.getProfession(), b.getProfession())), "One Cook, one Butcher: " + jobs);
        });
    }

    // Nhà rộng 32 khối nên chạm tới rương của bài thử bên cạnh (thứ tự các bài mỗi máy một khác): thu nhỏ nhà trong lúc thử.
    // Cả bài chạy gọn trong một tick nên không ảnh hưởng bài khác.
    @GameTest
    public void tannerTipsArrowsAndSewsLeather(GameTestHelper helper) {
        var base = com.tranquoc.soulfellow.config.SoulfellowConfig.get().base;
        int radius = base.radius;
        base.radius = 6;
        try {
            tannerAtWork(helper);
        } finally {
            base.radius = radius;
        }
        helper.succeed();
    }

    private static void tannerAtWork(GameTestHelper helper) {
        var level = helper.getLevel();
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos o = c.blockPosition();
        BlockPos site = o.offset(2, 0, 0);
        level.setBlockAndUpdate(site, Blocks.CAULDRON.defaultBlockState());
        level.setBlockAndUpdate(o.offset(0, 0, 2), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(o.offset(0, 0, 2));
        c.setHome(net.minecraft.core.GlobalPos.of(level.dimension(), o));
        c.setProfession(com.tranquoc.soulfellow.entity.CompanionProfession.TANNER, true);
        c.setJobSite(site);
        c.getBag().clearContent();
        wearIron(c);
        chest.setItem(0, potion(net.minecraft.world.item.alchemy.Potions.HEALING)); // thuốc có lợi: của chủ, không đụng
        chest.setItem(1, new ItemStack(Items.ARROW, 64));
        helper.assertTrue(com.tranquoc.soulfellow.ai.TannerWork.findWork(c, level, site) == null, "No harmful potion, no work");
        for (int i = 2; i < 5; i++) {
            chest.setItem(i, potion(net.minecraft.world.item.alchemy.Potions.POISON));
        }
        BlockPos work = com.tranquoc.soulfellow.ai.TannerWork.findWork(c, level, site);
        helper.assertTrue(site.equals(work), "Has arrows to dip");
        com.tranquoc.soulfellow.ai.TannerWork.service(c, level, site);
        helper.assertValueEqual(chest.countItem(Items.TIPPED_ARROW), 32, "tipped arrows in the chest");
        helper.assertValueEqual(chest.countItem(Items.ARROW) + c.getBag().countItem(Items.ARROW), 32, "plain arrows kept");
        helper.assertValueEqual(chest.countItem(Items.POTION), 2, "one poison and the healing potion left");
        helper.assertTrue(level.getBlockState(site).is(Blocks.CAULDRON), "Cauldron used up");
        helper.assertTrue(com.tranquoc.soulfellow.ai.TannerWork.findWork(c, level, site) == null, "Keeps 32 plain arrows");
        c.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        chest.setItem(10, new ItemStack(Items.LEATHER, 3));
        chest.setItem(11, new ItemStack(Items.RABBIT_HIDE, 5));
        c.getBag().addItem(new ItemStack(Items.CRAFTING_TABLE));
        com.tranquoc.soulfellow.ai.TannerWork.service(c, level, site);
        helper.assertTrue(c.getItemBySlot(EquipmentSlot.FEET).is(Items.LEATHER_BOOTS), "Boots from 3 Leather and 4 Rabbit Hide");
    }

    // ---------- Hoàn tác công trình, đất người khác khoanh ----------

    private static final java.util.Set<BlockPos> CLAIMED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static boolean claimListener;

    // Giả làm mod khoanh đất: cấm phá ở các ô CLAIMED qua sự kiện của Fabric.
    private static void claim(BlockPos pos) {
        if (!claimListener) {
            claimListener = true;
            net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register(
                    (level, player, at, state, blockEntity) -> !CLAIMED.contains(at));
        }
        CLAIMED.add(pos.immutable());
    }

    @GameTest
    public void claimsStopTheCompanion(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = helper.makeMockServerPlayerInLevel();
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos claimed = c.blockPosition().offset(2, 0, 0);
        BlockPos free = claimed.south();
        BlockPos claimedAir = claimed.above();
        for (BlockPos p : new BlockPos[] {claimed, free}) {
            level.setBlockAndUpdate(p, Blocks.DIRT.defaultBlockState());
        }
        claim(claimed);
        claim(claimedAir);
        var work = com.tranquoc.soulfellow.config.SoulfellowConfig.get().work;
        var stone = Blocks.STONE.defaultBlockState();
        boolean old = work.playerBreakEvents;
        work.playerBreakEvents = true;
        try {
            helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.mayBreak(c, level, claimed, level.getBlockState(claimed)), "No breaking in a claim");
            helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.mayPlace(c, level, claimedAir, stone), "No building in a claim");
            helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.mayBreak(c, level, free, level.getBlockState(free)), "Breaks outside");
            helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.mayPlace(c, level, free.above(), stone), "Builds outside");
        } finally {
            work.playerBreakEvents = old;
        }
        helper.succeed();
    }

    // Common Protection API (Flan, Get Off My Lawn): chỉ chạy khi có cài.
    @GameTest
    public void protectionApiStopsTheCompanion(GameTestHelper helper) throws ReflectiveOperationException {
        if (!com.tranquoc.soulfellow.compat.ClaimCompat.protectionApi()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = helper.makeMockServerPlayerInLevel();
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos claimed = c.blockPosition().offset(2, 0, 0);
        level.setBlockAndUpdate(claimed, Blocks.DIRT.defaultBlockState());
        Class<?> type = Class.forName("eu.pb4.common.protection.api.ProtectionProvider");
        Object provider = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "isProtected" -> args[1].equals(claimed) || args[1].equals(claimed.above());
                    case "canBreakBlock", "canPlaceBlock" -> !(args[1].equals(claimed) || args[1].equals(claimed.above()));
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "test";
                    default -> method.getReturnType() == boolean.class ? (Object) true : null;
                });
        Class.forName("eu.pb4.common.protection.api.CommonProtection")
                .getMethod("register", net.minecraft.resources.Identifier.class, type)
                .invoke(null, net.minecraft.resources.Identifier.fromNamespaceAndPath("soulfellow", "test"), provider);
        var stone = Blocks.STONE.defaultBlockState();
        helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.mayBreak(c, level, claimed, level.getBlockState(claimed)), "API: no breaking");
        helper.assertFalse(com.tranquoc.soulfellow.ai.BlockBreaking.mayPlace(c, level, claimed.above(), stone), "API: no building");
        helper.assertTrue(com.tranquoc.soulfellow.ai.BlockBreaking.mayPlace(c, level, claimed.above().south(2).below(), stone), "API: free outside");
        helper.succeed();
    }

    private static Runnable runGoal(net.minecraft.world.entity.ai.goal.Goal goal) {
        boolean[] running = {false};
        return () -> {
            if (running[0]) {
                if (goal.canContinueToUse()) {
                    goal.tick();
                } else {
                    goal.stop();
                    running[0] = false;
                }
            } else if (goal.canUse()) {
                goal.start();
                running[0] = true;
            }
        };
    }

    // Xây một nhà kho nhỏ (đào 1 ô đất, tường cao 5 khối, Cửa, Kính, Đuốc, Rương) rồi bảo hoàn tác: dỡ hết, đồ về đủ, lấp lại đất.
    // Rương chủ đã cất đồ thì để nguyên; khối chủ tự đặt thêm cũng vậy.
    @GameTest(maxTicks = 4000)
    public void undoTakesTheBuildingDown(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = helper.makeMockServerPlayerInLevel();
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos o = c.blockPosition();
        for (int x = -1; x < 7; x++) {
            for (int z = -1; z < 7; z++) {
                level.setBlockAndUpdate(o.offset(x, -2, z), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(o.offset(x, -1, z), Blocks.DIRT.defaultBlockState());
            }
        }
        java.util.List<com.tranquoc.soulfellow.blueprint.Blueprint.Entry> blocks = new java.util.ArrayList<>();
        java.util.function.BiConsumer<BlockPos, net.minecraft.world.level.block.state.BlockState> add =
                (p, s) -> blocks.add(new com.tranquoc.soulfellow.blueprint.Blueprint.Entry(p, s));
        add.accept(new BlockPos(1, 0, 1), Blocks.OAK_PLANKS.defaultBlockState()); // thay ô đất
        for (int y = 1; y <= 5; y++) {
            add.accept(new BlockPos(0, y, 0), Blocks.OAK_PLANKS.defaultBlockState());
        }
        add.accept(new BlockPos(1, 1, 0), Blocks.GLASS.defaultBlockState());
        add.accept(new BlockPos(2, 1, 0), Blocks.CHEST.defaultBlockState());
        add.accept(new BlockPos(0, 1, 2), Blocks.CHEST.defaultBlockState());
        add.accept(new BlockPos(2, 1, 2), Blocks.TORCH.defaultBlockState());
        var door = Blocks.OAK_DOOR.defaultBlockState();
        add.accept(new BlockPos(0, 1, 1), door);
        add.accept(new BlockPos(0, 2, 1), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        blocks.sort(java.util.Comparator.comparingInt(e -> e.pos().getY()));
        BlockPos anchor = o.offset(2, -1, 2);
        var bp = new com.tranquoc.soulfellow.blueprint.Blueprint("test:undo", 3, 6, 3, blocks, java.util.List.of(new BlockPos(2, 0, 1)));
        com.tranquoc.soulfellow.blueprint.Blueprints.putDynamic(bp);
        c.getBag().clearContent();
        c.setCommand(com.tranquoc.soulfellow.control.Command.FOLLOW);
        for (ItemStack s : new ItemStack[] {new ItemStack(Items.OAK_PLANKS, 6), new ItemStack(Items.GLASS), new ItemStack(Items.CHEST, 2),
                new ItemStack(Items.TORCH), new ItemStack(Items.OAK_DOOR), new ItemStack(Items.SCAFFOLDING, 8), new ItemStack(Items.IRON_AXE)}) {
            c.getBag().addItem(s);
        }
        c.assignBuild("test:undo", anchor, 0);
        BlockPos fullChest = anchor.offset(2, 1, 0);
        BlockPos ownBlock = anchor.offset(1, 1, 2);
        var goal = new com.tranquoc.soulfellow.ai.CompanionBuildGoal(c);
        Runnable tick = runGoal(goal);
        int[] stage = {0};
        helper.onEachTick(() -> {
            owner.setPos(o.getX() - 0.5, o.getY(), o.getZ() - 0.5);
            tick.run();
            if (stage[0] == 0 && c.getBuildId() == null) {
                stage[0] = 1;
                helper.assertTrue(level.getBlockState(anchor.offset(0, 5, 0)).is(Blocks.OAK_PLANKS)
                        && level.getBlockState(anchor.offset(0, 2, 1)).is(Blocks.OAK_DOOR), "Built first");
                helper.assertValueEqual(c.getBag().countItem(Items.OAK_PLANKS), 0, "planks used");
                ((net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(fullChest)).setItem(0, new ItemStack(Items.DIAMOND));
                c.getBag().addItem(new ItemStack(Items.DIRT, 2)); // đất đã đào (bài thử không có việc nhặt đồ)
                level.setBlockAndUpdate(ownBlock, Blocks.BRICKS.defaultBlockState());
                // lưu rồi đọc lại nhật ký
                var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                        net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
                c.getBuildJournal().save(out);
                var before = java.util.Map.copyOf(c.getBuildJournal().changes());
                c.getBuildJournal().load(net.minecraft.world.level.storage.TagValueInput.create(
                        net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), out.buildResult()));
                helper.assertTrue(before.equals(c.getBuildJournal().changes()) && before.size() == 12, "Journal survives a reload: " + before.size());
                com.tranquoc.soulfellow.command.ChatCommands.undoBuild(c);
                helper.assertTrue(c.getBuildId() != null, "Undo accepted");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 1 && c.getBuildId() == null, "Still working: " + stage[0] + " " + c.getBuildId() + " " + goal.debugReason() + " at " + c.blockPosition().subtract(anchor));
            for (var e : blocks) {
                BlockPos p = anchor.offset(e.pos());
                var want = p.equals(fullChest) ? Blocks.CHEST : e.pos().getY() == 0 ? Blocks.DIRT : Blocks.AIR;
                helper.assertTrue(level.getBlockState(p).is(want), "At " + e.pos() + ": " + level.getBlockState(p));
            }
            helper.assertTrue(level.getBlockState(anchor.offset(2, 0, 1)).is(Blocks.DIRT), "Dug hole filled again");
            helper.assertTrue(level.getBlockState(ownBlock).is(Blocks.BRICKS), "Owner's own block stays");
            helper.assertTrue(c.getBag().countItem(Items.OAK_PLANKS) == 6 && c.getBag().countItem(Items.GLASS) == 1
                    && c.getBag().countItem(Items.CHEST) == 1 && c.getBag().countItem(Items.TORCH) == 1
                    && c.getBag().countItem(Items.OAK_DOOR) == 1 && c.getBag().countItem(Items.SCAFFOLDING) == 8, "Everything back: " + c.getBag());
            helper.assertTrue(c.getBuildJournal().changes().keySet().equals(java.util.Set.of(fullChest)), "Only the full chest is remembered");
        });
    }

    // Mẫu Nhà nhỏ thật (mái dốc cao 7 khối, Giường, Cửa): dỡ được hết, không sót khối nào trên mái.
    @GameTest(maxTicks = 12000)
    public void undoTakesTheSmallHouseDown(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = helper.makeMockServerPlayerInLevel();
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos o = c.blockPosition();
        BlockPos anchor = o.offset(2, 0, 2);
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-2, -1, -2), o.offset(12, 9, 12))) {
            level.setBlock(p, p.getY() < o.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
        // Nhà to hơn khung thử: giữ các chunk quanh nhà luôn chạy, không thì bạn đồng hành bước sang là đứng im.
        for (int x = (o.getX() - 4) >> 4; x <= (o.getX() + 14) >> 4; x++) {
            for (int z = (o.getZ() - 4) >> 4; z <= (o.getZ() + 14) >> 4; z++) {
                level.setChunkForced(x, z, true);
            }
        }
        String id = "soulfellow:small_house";
        var house = com.tranquoc.soulfellow.blueprint.Blueprints.get(id);
        for (var e : house.blocks()) {
            // Cửa mở sẵn: bạn đồng hành trong bài thử không có hành vi mở cửa
            var placed = e.state().hasProperty(net.minecraft.world.level.block.DoorBlock.OPEN)
                    ? e.state().setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true) : e.state();
            level.setBlock(anchor.offset(e.pos()), placed, 18);
            boolean second = e.state().getValueOrElse(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER
                    || e.state().getValueOrElse(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT)
                    == net.minecraft.world.level.block.state.properties.BedPart.HEAD;
            if (!second && !e.state().is(Blocks.STRUCTURE_VOID)) {
                c.getBuildJournal().placed(level, id, anchor, anchor.offset(e.pos()), e.state());
            }
        }
        c.getBag().clearContent();
        c.getBag().addItem(new ItemStack(Items.IRON_AXE));
        c.getBag().addItem(new ItemStack(Items.IRON_PICKAXE));
        c.getBag().addItem(new ItemStack(Items.COBBLESTONE, 16));
        com.tranquoc.soulfellow.command.ChatCommands.undoBuild(c);
        Runnable tick = runGoal(new com.tranquoc.soulfellow.ai.CompanionBuildGoal(c));
        helper.onEachTick(() -> {
            owner.setPos(o.getX() - 0.5, o.getY(), o.getZ() - 0.5);
            tick.run();
        });
        helper.succeedWhen(() -> {
            long left = house.blocks().stream().filter(e -> !level.getBlockState(anchor.offset(e.pos())).isAir()).count();
            helper.assertTrue(c.getBuildId() == null, "Still working, left " + left);
            helper.assertTrue(left == 0, "Blocks left behind: " + left + " " + c.getBuildJournal().changes());
        });
    }

    @GameTest
    public void undoIsUnderstoodInChat(GameTestHelper helper) {
        var undo = com.tranquoc.soulfellow.command.ChatCommands.Intent.BUILD_UNDO;
        var cancel = com.tranquoc.soulfellow.command.ChatCommands.Intent.BUILD_CANCEL;
        var stay = com.tranquoc.soulfellow.command.ChatCommands.Intent.STAY;
        for (var e : java.util.Map.of("hoàn tác đi", undo, "dỡ nhà vừa xây nhé", undo, "undo", undo, "thôi hoàn tác", cancel,
                "thôi xây", cancel, "thôi dỡ", cancel, "đứng đó", stay).entrySet()) {
            helper.assertTrue(com.tranquoc.soulfellow.command.ChatCommands.parse(com.tranquoc.soulfellow.command.ChatCommands.normalize(e.getKey())) == e.getValue(),
                    "Chat: " + e.getKey());
        }
        helper.succeed();
    }

    // Có Swift Vein: bạn đồng hành phá cả mạch to, đủ than mà chỉ rơi vài chồng.
    @GameTest
    public void companionMinesBigVeinWithoutLitter(GameTestHelper helper) {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("swiftvein")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = helper.makeMockServerPlayerInLevel();
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos base = c.blockPosition().offset(2, 0, 0);
        for (BlockPos p : BlockPos.betweenClosed(base, base.offset(3, 3, 3))) {
            level.setBlockAndUpdate(p, Blocks.COAL_ORE.defaultBlockState());
        }
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        com.tranquoc.soulfellow.ai.BlockBreaking.breakBlock(c, level, base, level.getBlockState(base));
        helper.assertTrue(level.getBlockState(base.offset(3, 3, 3)).isAir(), "Whole vein broken");
        var items = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(8.0), e -> e.getItem().is(Items.COAL));
        helper.assertValueEqual(items.stream().mapToInt(e -> e.getItem().getCount()).sum(), 64, "coal dropped");
        helper.assertTrue(items.size() <= 3, "Few item entities: " + items.size());
        helper.succeed();
    }

    // Cầm Thỏi đồng (hoặc Đồng thô) là công thức Bi đông hiện trong sổ.
    @GameTest
    public void copperUnlocksTheCanteen(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var key = net.minecraft.resources.ResourceKey.create(Registries.RECIPE, Soulfellow.id("canteen"));
        helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), "Canteen recipe loads");
        helper.assertFalse(player.getRecipeBook().contains(key), "Locked at first");
        ItemStack copper = new ItemStack(Items.COPPER_INGOT);
        player.getInventory().add(copper);
        net.minecraft.advancements.triggers.CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), new ItemStack(Items.COPPER_INGOT));
        helper.assertTrue(player.getRecipeBook().contains(key), "Copper unlocks the Canteen");
        helper.succeed();
    }

    // Mọi công thức của Soulfellow đều có chỗ mở khoá, cầm đúng nguyên liệu là hiện trong sổ.
    @GameTest
    public void everyRecipeCanBeUnlocked(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var rewarded = new java.util.HashSet<net.minecraft.resources.Identifier>();
        server.getAdvancements().getAllAdvancements().forEach(a -> a.value().rewards().recipes().forEach(r -> rewarded.add(r.identifier())));
        var missing = server.getRecipeManager().getRecipes().stream().map(r -> r.id().identifier())
                .filter(id -> id.getNamespace().equals(Soulfellow.MOD_ID) && !rewarded.contains(id)).toList();
        helper.assertTrue(missing.isEmpty(), "Recipes nobody can unlock: " + missing);
        for (var id : rewarded) {
            if (id.getNamespace().equals(Soulfellow.MOD_ID)) {
                helper.assertTrue(server.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(Registries.RECIPE, id)).isPresent(), "Unlocks a missing recipe: " + id);
            }
        }
        var player = helper.makeMockServerPlayerInLevel();
        for (var e : java.util.Map.of("minecraft:gold_nugget", "badge_warrior", "soulfellow:bond_template", "bond_upgrade_iron",
                "minecraft:bone_block", "soul_altar", "minecraft:paper", "seasonal_almanac").entrySet()) {
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(e.getKey()));
            player.getInventory().add(new ItemStack(item));
            net.minecraft.advancements.triggers.CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), new ItemStack(item));
            var key = net.minecraft.resources.ResourceKey.create(Registries.RECIPE, Soulfellow.id(e.getValue()));
            helper.assertTrue(player.getRecipeBook().contains(key), e.getKey() + " unlocks " + e.getValue());
        }
        helper.succeed();
    }

    private static void wearIron(SoulfellowEntity c) {
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
    }

    // Đồ tể: 8 thỏ (1 có tên) → mổ còn 6; con có tên sống. Sau đó cho ăn để sinh con.
    @GameTest(maxTicks = 900)
    public void butcherKeepsTheHerd(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = helper.makeMockServerPlayerInLevel();
        SoulfellowEntity c = ownedCompanion(helper, owner);
        BlockPos o = c.blockPosition();
        for (int x = -1; x < 6; x++) {
            for (int z = -1; z < 6; z++) {
                level.setBlockAndUpdate(o.offset(x, -1, z), Blocks.STONE.defaultBlockState());
            }
        }
        BlockPos site = o.offset(0, 0, 1);
        level.setBlockAndUpdate(site, Blocks.SMOKER.defaultBlockState());
        c.setHome(net.minecraft.core.GlobalPos.of(level.dimension(), o));
        c.setProfession(com.tranquoc.soulfellow.entity.CompanionProfession.BUTCHER, true);
        c.setJobSite(site);
        c.getBag().clearContent();
        c.getBag().setItem(0, new ItemStack(Items.IRON_AXE));
        java.util.List<net.minecraft.world.entity.animal.Animal> rabbits = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            var rabbit = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.RABBIT, 2 + i % 3, 1, 2 + i / 3);
            rabbit.setAge(0);
            rabbits.add(rabbit);
        }
        var pet = rabbits.get(0);
        pet.setCustomName(net.minecraft.network.chat.Component.literal("Bông"));
        var goal = new com.tranquoc.soulfellow.ai.CompanionHerdGoal(c);
        boolean[] running = {false};
        helper.onEachTick(() -> {
            owner.setPos(o.getX() + 0.5, o.getY(), o.getZ() + 0.5);
            if (running[0]) {
                if (goal.canContinueToUse()) {
                    goal.tick();
                } else {
                    goal.stop();
                    running[0] = false;
                }
            } else if (goal.canUse()) {
                goal.start();
                running[0] = true;
            }
            if (rabbits.stream().filter(net.minecraft.world.entity.Entity::isAlive).count() == 6 && c.getBag().countItem(Items.CARROT) == 0) {
                c.getBag().addItem(new ItemStack(Items.CARROT, 2)); // giờ mới có đồ ăn
            }
        });
        helper.succeedWhen(() -> {
            long alive = rabbits.stream().filter(net.minecraft.world.entity.Entity::isAlive).count();
            helper.assertTrue(alive == 6 && pet.isAlive(), "Six left, the named one too: " + alive + " home=" + c.isAtHome() + " " + sky(level));
            helper.assertTrue(rabbits.stream().filter(r -> r.isAlive() && r.isInLove()).count() >= 2, "Then feeds two of them");
        });
    }

    // Gộp file ngôn ngữ của mọi mod cùng tên miền soulfellow (Soulfellow và Soulfellow Extras), như game gộp khi nạp.
    private static com.google.gson.JsonObject readLang(String lang) {
        com.google.gson.JsonObject merged = new com.google.gson.JsonObject();
        try {
            var urls = Soulfellow.class.getClassLoader().getResources("assets/soulfellow/lang/" + lang + ".json");
            while (urls.hasMoreElements()) {
                try (var in = urls.nextElement().openStream()) {
                    var json = com.google.gson.JsonParser.parseReader(
                            new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    json.entrySet().forEach(e -> merged.add(e.getKey(), e.getValue()));
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot read " + lang, e);
        }
        return merged;
    }

    // Bi đông nước bẩn đặt lên Lửa trại: chín thì rơi ra Bi đông nước sạch, giữ số ngụm. Bi đông sạch hoặc cạn thì không đun.
    @GameTest(maxTicks = 500)
    public void dirtyCanteenBoilsClean(GameTestHelper helper) {
        var level = helper.getLevel();
        ItemStack canteen = new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CANTEEN);
        com.tranquoc.soulfellow.survival.CanteenItem.fill(canteen, true);
        canteen.setDamageValue(3);
        var recipes = level.getServer().getRecipeManager();
        var furnace = net.minecraft.world.item.crafting.RecipeType.SMELTING;
        var input = new net.minecraft.world.item.crafting.SingleRecipeInput(canteen);
        ItemStack smelted = recipes.getRecipeFor(furnace, input, level).orElseThrow().value().assemble(input);
        helper.assertTrue(!com.tranquoc.soulfellow.survival.CanteenItem.dirty(smelted)
                && com.tranquoc.soulfellow.survival.CanteenItem.sips(smelted) == 5, "Furnace: clean, sips kept");
        helper.assertTrue(recipes.getRecipeFor(furnace, new net.minecraft.world.item.crafting.SingleRecipeInput(smelted), level).isEmpty(), "Clean water is not boiled again");
        ItemStack empty = canteen.copy();
        empty.setDamageValue(com.tranquoc.soulfellow.survival.CanteenItem.SIPS);
        helper.assertTrue(recipes.getRecipeFor(furnace, new net.minecraft.world.item.crafting.SingleRecipeInput(empty), level).isEmpty(), "Nothing to boil");
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, Blocks.CAMPFIRE.defaultBlockState());
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, canteen);
        helper.useBlock(pos, player);
        helper.assertTrue(player.getMainHandItem().isEmpty(), "Canteen placed on the campfire");
        helper.succeedWhen(() -> {
            var items = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(helper.absolutePos(pos)).inflate(3.0));
            helper.assertTrue(items.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem).anyMatch(s ->
                    s.is(com.tranquoc.soulfellow.registry.ExtrasItems.CANTEEN) && !com.tranquoc.soulfellow.survival.CanteenItem.dirty(s)
                    && com.tranquoc.soulfellow.survival.CanteenItem.sips(s) == 5), "Clean canteen pops out");
        });
    }

    // Còn nước sạch mà bấm vào sông hồ thì uống tiếp, không bị nước bẩn đè lên; ngồi xổm hoặc cạn rồi mới múc.
    @GameTest
    public void canteenKeepsCleanWater(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos water = new BlockPos(1, 1, 1);
        for (BlockPos p : BlockPos.betweenClosed(0, 1, 0, 2, 1, 2)) {
            helper.setBlock(p, Blocks.STONE);
        }
        helper.setBlock(water, Blocks.WATER);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var at = helper.absolutePos(water);
        player.setPos(at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5);
        player.setXRot(90.0F);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        ItemStack canteen = new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CANTEEN);
        com.tranquoc.soulfellow.survival.CanteenItem.fill(canteen, false);
        canteen.setDamageValue(1);
        player.setItemInHand(hand, canteen);
        canteen.use(level, player, hand);
        helper.assertTrue(!com.tranquoc.soulfellow.survival.CanteenItem.dirty(player.getMainHandItem())
                && com.tranquoc.soulfellow.survival.CanteenItem.sips(player.getMainHandItem()) == 7, "Clean water kept");
        player.stopUsingItem();
        player.setShiftKeyDown(true);
        canteen.use(level, player, hand);
        helper.assertTrue(com.tranquoc.soulfellow.survival.CanteenItem.dirty(player.getMainHandItem())
                && com.tranquoc.soulfellow.survival.CanteenItem.sips(player.getMainHandItem()) == 8, "Sneaking refills");
        player.setShiftKeyDown(false);
        com.tranquoc.soulfellow.survival.CanteenItem.fill(canteen, false);
        canteen.setDamageValue(com.tranquoc.soulfellow.survival.CanteenItem.SIPS);
        canteen.use(level, player, hand);
        helper.assertTrue(com.tranquoc.soulfellow.survival.CanteenItem.dirty(player.getMainHandItem()), "An empty canteen refills");
        helper.succeed();
    }

    // Uống Bi đông có tiếng ừng ực trong lúc uống (4 lần), chứ không chỉ một tiếng lúc xong; tiếng riêng của bình kim loại.
    @GameTest
    public void canteenGulps(GameTestHelper helper) {
        int[] gulps = {0};
        var drinker = new net.minecraft.world.entity.animal.pig.Pig(net.minecraft.world.entity.EntityTypes.PIG, helper.getLevel()) {
            @Override
            public void playSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
                if (sound == com.tranquoc.soulfellow.registry.ModSounds.CANTEEN_DRINK) {
                    gulps[0]++;
                }
            }
        };
        ItemStack canteen = new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CANTEEN);
        for (int left = canteen.getUseDuration(drinker); left >= 0; left--) {
            canteen.onUseTick(helper.getLevel(), drinker, left);
        }
        helper.assertTrue(gulps[0] == 4, "Gulps: " + gulps[0]);
        // Tiếng Bi đông mượn tiếng của game: đổi bản Minecraft mà game đổi tên tiếng thì bài này bắt được.
        try (var reader = new java.io.InputStreamReader(SoulfellowGameTest.class.getResourceAsStream("/assets/soulfellow/sounds.json"))) {
            int borrowed = 0;
            for (var entry : com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                for (var sound : entry.getValue().getAsJsonObject().getAsJsonArray("sounds")) {
                    if (sound.isJsonObject() && sound.getAsJsonObject().has("type")) {
                        String name = sound.getAsJsonObject().get("name").getAsString();
                        helper.assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(net.minecraft.resources.Identifier.parse(name)), "Missing sound " + name);
                        borrowed++;
                    }
                }
            }
            helper.assertTrue(borrowed == 4, "Borrowed sounds: " + borrowed);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        helper.succeed();
    }

    // Khiên ở tay chính, Bi đông ở tay phụ: ngồi xổm mà bấm lúc khát thì khiên nhường; đủ nước, cạn nước hay đứng thẳng thì không.
    @GameTest
    public void shieldYieldsToCanteen(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack canteen = new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CANTEEN);
        com.tranquoc.soulfellow.survival.CanteenItem.fill(canteen, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
        player.setItemInHand(InteractionHand.OFF_HAND, canteen);
        var thirst = com.tranquoc.soulfellow.survival.Thirst.of(player);
        thirst.setLevel(8);
        helper.assertTrue(!yields(player), "Standing: the shield blocks");
        player.setShiftKeyDown(true);
        helper.assertTrue(yields(player), "Sneaking and thirsty: drink");
        thirst.setLevel(20);
        helper.assertTrue(!yields(player), "Not thirsty: the shield blocks");
        thirst.setLevel(8);
        canteen.setDamageValue(com.tranquoc.soulfellow.survival.CanteenItem.SIPS);
        helper.assertTrue(!yields(player), "Empty canteen: the shield blocks");
        player.discard();
        helper.succeed();
    }

    private static boolean yields(Player player) {
        return com.tranquoc.soulfellow.survival.CanteenItem.shieldYields(player, player.level(), InteractionHand.MAIN_HAND)
                == net.minecraft.world.InteractionResult.FAIL;
    }

    // Siêu khó bật luật nhẹ tay: khát, say nắng dừng ở 5 tim; tắt thì giết được như độ khó Khó. Thế giới thường không đổi gì.
    @GameTest
    public void gentleHardcoreStopsAtHalf(GameTestHelper helper) {
        var hard = net.minecraft.world.Difficulty.HARD;
        helper.assertTrue(com.tranquoc.soulfellow.survival.Thirst.hurts(11.0F, hard, true), "Gentle: still hurts above half");
        helper.assertTrue(!com.tranquoc.soulfellow.survival.Thirst.hurts(10.0F, hard, true), "Gentle: stops at half");
        helper.assertTrue(com.tranquoc.soulfellow.survival.Thirst.hurts(1.0F, hard, false), "Hard: can kill");
        helper.assertTrue(!com.tranquoc.soulfellow.survival.Thirst.hurts(1.0F, net.minecraft.world.Difficulty.NORMAL, false), "Normal: stops at 1");
        helper.assertTrue(!com.tranquoc.soulfellow.survival.Thirst.hurts(10.0F, net.minecraft.world.Difficulty.EASY, false), "Easy: stops at 10");
        helper.assertTrue(!com.tranquoc.soulfellow.extras.ExtrasRules.gentle(), "Not a hardcore world: no effect");
        helper.succeed();
    }

    // Đang được bảo hộ người mới: thanh nước luôn đầy, chạy nhảy cũng không khát; hết bảo hộ thì khát lại như thường.
    @GameTest
    public void newcomerNeverThirsts(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = false;
        var thirst = com.tranquoc.soulfellow.survival.Thirst.of(player);
        com.tranquoc.soulfellow.survival.Temperature.of(player).setNewcomerLeft(1200);
        thirst.setLevel(3);
        for (int i = 0; i < 40; i++) {
            player.causeFoodExhaustion(20.0F);
            com.tranquoc.soulfellow.survival.Thirst.tick(player);
        }
        helper.assertTrue(thirst.level() == 20, "Protected: always full, got " + thirst.level());
        com.tranquoc.soulfellow.survival.Temperature.of(player).setNewcomerLeft(0);
        for (int i = 0; i < 5; i++) {
            player.causeFoodExhaustion(20.0F);
            com.tranquoc.soulfellow.survival.Thirst.tick(player);
        }
        helper.assertTrue(thirst.level() < 20, "Protection over: thirst drains again");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    // Nâng cấp Bi đông ở Bàn chế tạo: đựng nhiều hơn, giữ đúng số ngụm, nước bẩn vẫn bẩn, Bi đông cạn vẫn cạn; bậc nào cũng đun được.
    @GameTest
    public void canteenUpgradesKeepWater(GameTestHelper helper) {
        ItemStack canteen = new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CANTEEN);
        com.tranquoc.soulfellow.survival.CanteenItem.fill(canteen, true);
        com.tranquoc.soulfellow.survival.CanteenItem.setSips(canteen, 5);
        canteen.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Water"));
        net.minecraft.world.item.Item[] materials = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.AMETHYST_SHARD, Items.EMERALD, Items.LAPIS_BLOCK,
                Items.REDSTONE_BLOCK, Items.DIAMOND, Items.NETHERITE_INGOT};
        for (int tier = 0; tier < materials.length; tier++) {
            canteen = upgraded(helper, canteen, materials[tier], tier == materials.length - 1);
            helper.assertValueEqual(com.tranquoc.soulfellow.survival.CanteenItem.capacity(canteen), 8 * (tier + 2), "capacity of tier " + tier);
            helper.assertValueEqual(com.tranquoc.soulfellow.survival.CanteenItem.sips(canteen), 5, "sips kept at tier " + tier);
            helper.assertTrue(com.tranquoc.soulfellow.survival.CanteenItem.dirty(canteen)
                    && canteen.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "Dirty water and name are kept");
            var input = new net.minecraft.world.item.crafting.SingleRecipeInput(canteen);
            ItemStack boiled = helper.getLevel().getServer().getRecipeManager()
                    .getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMELTING, input, helper.getLevel()).orElseThrow().value().assemble(input);
            helper.assertTrue(boiled.is(canteen.getItem()) && !com.tranquoc.soulfellow.survival.CanteenItem.dirty(boiled)
                    && com.tranquoc.soulfellow.survival.CanteenItem.sips(boiled) == 5, "Every tier boils, water kept");
        }
        ItemStack empty = new ItemStack(com.tranquoc.soulfellow.registry.ExtrasItems.CANTEEN);
        com.tranquoc.soulfellow.survival.CanteenItem.setSips(empty, 0);
        helper.assertValueEqual(com.tranquoc.soulfellow.survival.CanteenItem.sips(upgraded(helper, empty, Items.IRON_INGOT, false)), 0, "an empty one stays empty");
        com.tranquoc.soulfellow.survival.CanteenItem.fill(canteen, false);
        helper.assertValueEqual(com.tranquoc.soulfellow.survival.CanteenItem.sips(canteen), 72, "filled to the brim");
        helper.succeed();
    }

    private static ItemStack upgraded(GameTestHelper helper, ItemStack canteen, net.minecraft.world.item.Item material, boolean tall) {
        ItemStack none = ItemStack.EMPTY;
        ItemStack m = new ItemStack(material);
        var input = tall ? net.minecraft.world.item.crafting.CraftingInput.of(1, 2, List.of(m, canteen))
                : net.minecraft.world.item.crafting.CraftingInput.of(3, 3, List.of(none, m, none, m, canteen, m, none, m, none));
        return helper.getLevel().getServer().getRecipeManager()
                .getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, helper.getLevel()).orElseThrow().value().assemble(input);
    }
}
