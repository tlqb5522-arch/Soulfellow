package com.tranquoc.soulfellow.talk;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.command.ChatCommands;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.CompanionMemories;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.personality.Trait;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

// Trò chuyện tầng 2: câu chủ nói mà lệnh chat không hiểu thì gửi OpenAI (Chat Completions) kèm hoàn cảnh của com
// (tên, tính cách, bậc vòng, máu, túi đồ, nơi chốn, mùa, kỷ niệm). Model trả JSON {"say": ..., "action": ...}:
// com nói câu "say" trong khung chat, "action" (nếu có) là một lệnh có sẵn (đi theo, ở yên, làm việc...).
// Gọi mạng ở luồng riêng, kết quả đẩy về luồng server. Lỗi / hết giờ thì com trả lời như tầng 1.
public final class CompanionChatAI {
    // Lệnh model được phép gọi (tên Intent).
    private static final List<String> ACTIONS = List.of("NONE", "FOLLOW", "STAY", "AGGRESSIVE", "DEFENSIVE", "WORK",
            "WORK_STOP", "CAMP", "SHELTER", "HUNGER", "STATUS_QUERY", "WORK_QUERY");

    private static HttpClient client;
    private static final Map<UUID, Long> BUSY_UNTIL = new HashMap<>();          // chủ → mốc được hỏi tiếp (ms)
    private static final Map<UUID, Deque<String[]>> HISTORY = new HashMap<>();   // com → [câu chủ, câu com]
    private static boolean warnedOnce;

    private CompanionChatAI() {
    }

    private static SoulfellowConfig.Ai cfg() {
        return SoulfellowConfig.get().talk.ai;
    }

    public static boolean available() {
        SoulfellowConfig.Talk talk = SoulfellowConfig.get().talk;
        return talk.enabled && talk.ai.enabled && !talk.ai.apiKey.isBlank();
    }

    // Gọi trên luồng server. Trả về false nếu không hỏi (tắt, thiếu khóa, đang chờ câu trước) để bên gọi tự trả lời.
    public static boolean ask(SoulfellowEntity companion, ServerPlayer owner, String said) {
        if (!available() || said.isBlank()) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        Long busy = BUSY_UNTIL.get(owner.getUUID());
        if (busy != null && nowMs < busy) {
            return false;
        }
        SoulfellowConfig.Ai ai = cfg();
        BUSY_UNTIL.put(owner.getUUID(), nowMs + ai.timeoutSeconds * 1000L);
        String body = requestBody(companion, owner, said, ai).toString();
        HttpRequest request = HttpRequest.newBuilder(URI.create(ai.endpoint))
                .timeout(Duration.ofSeconds(ai.timeoutSeconds))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + ai.apiKey.trim())
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        MinecraftServer server = owner.level().getServer();
        UUID ownerId = owner.getUUID();
        int cooldownMs = ai.cooldownSeconds * 1000;
        http().sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            Reply reply = null;
            String problem = null;
            if (error != null) {
                problem = error.getClass().getSimpleName() + ": " + error.getMessage();
            } else if (response.statusCode() / 100 != 2) {
                problem = "HTTP " + response.statusCode() + ": " + shorten(response.body(), 300);
            } else {
                reply = parse(response.body());
                if (reply == null) {
                    problem = "Unreadable reply: " + shorten(response.body(), 300);
                }
            }
            Reply done = reply;
            String fail = problem;
            server.execute(() -> {
                BUSY_UNTIL.put(ownerId, System.currentTimeMillis() + cooldownMs);
                if (companion.isRemoved()) {
                    return;
                }
                if (done == null) {
                    Soulfellow.LOGGER.warn("[TalkAI] Request failed: {}", fail);
                    companion.tellOwner(Component.translatable(warnedOnce ? "soulfellow.chat.reply.unknown" : "soulfellow.talk.ai.error"));
                    warnedOnce = true;
                    return;
                }
                deliver(companion, said, done);
            });
        });
        return true;
    }

    private static HttpClient http() {
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        }
        return client;
    }

    private static void deliver(SoulfellowEntity companion, String said, Reply reply) {
        String text = reply.say().replace('\n', ' ').trim();
        int max = cfg().maxReplyChars;
        if (text.length() > max) {
            text = text.substring(0, max).trim() + "…";
        }
        ChatCommands.Intent intent = toIntent(reply.action());
        if (!text.isEmpty()) {
            companion.tellOwner(Component.literal(text));
        }
        if (intent != null) {
            // Đã nói bằng lời của model: lệnh đơn giản làm lặng lẽ, lệnh có thể thất bại thì vẫn để com báo.
            ChatCommands.applyAction(companion, intent, !text.isEmpty() && quietIntent(intent));
        }
        Deque<String[]> history = HISTORY.computeIfAbsent(companion.getUUID(), k -> new ArrayDeque<>());
        history.addLast(new String[]{said, text});
        while (history.size() > cfg().historyTurns) {
            history.removeFirst();
        }
        Soulfellow.LOGGER.info("[TalkAI] {} replied (action {})", companion.getDisplayName().getString(), reply.action());
    }

    private static boolean quietIntent(ChatCommands.Intent intent) {
        return switch (intent) {
            case FOLLOW, STAY, AGGRESSIVE, DEFENSIVE, WORK_STOP -> true;
            default -> false;
        };
    }

    public static ChatCommands.Intent toIntent(String action) {
        if (action == null || !ACTIONS.contains(action) || action.equals("NONE")) {
            return null;
        }
        try {
            return ChatCommands.Intent.valueOf(action);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---------- Yêu cầu ----------

    private static JsonObject requestBody(SoulfellowEntity companion, ServerPlayer owner, String said, SoulfellowConfig.Ai ai) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", systemPrompt(companion, owner)));
        Deque<String[]> history = HISTORY.get(companion.getUUID());
        if (history != null) {
            for (String[] turn : history) {
                messages.add(message("user", turn[0]));
                JsonObject past = new JsonObject();
                past.addProperty("say", turn[1]);
                past.addProperty("action", "NONE");
                messages.add(message("assistant", past.toString()));
            }
        }
        messages.add(message("user", said));
        JsonObject body = new JsonObject();
        body.addProperty("model", ai.model);
        body.add("messages", messages);
        JsonObject format = new JsonObject();
        format.addProperty("type", "json_object");
        body.add("response_format", format);
        body.addProperty("max_completion_tokens", ai.maxOutputTokens);
        if (!ai.reasoningEffort.isBlank()) {
            body.addProperty("reasoning_effort", ai.reasoningEffort.trim());
        }
        return body;
    }

    private static JsonObject message(String role, String content) {
        JsonObject m = new JsonObject();
        m.addProperty("role", role);
        m.addProperty("content", content);
        return m;
    }

    static String systemPrompt(SoulfellowEntity companion, ServerPlayer owner) {
        StringBuilder s = new StringBuilder();
        String name = companion.getDisplayName().getString();
        s.append("You are ").append(name).append(", a companion who plays Minecraft (Java Edition) alongside your friend ")
                .append(owner.getName().getString()).append(". You are a person-like friend in the game world, not an assistant and not an AI. ")
                .append("Speak casually like a real player chatting, in the SAME language the friend uses. In Vietnamese you call yourself \"")
                .append(companion.getPronouns().self(companion.getGender())).append("\" and call your friend \"")
                .append(companion.getPronouns().other(companion.getOwnerTitle()))
                .append("\"; if the friend clearly switches how you two address each other, follow the friend. ")
                .append("Keep replies to 1-2 short sentences, at most ").append(cfg().maxReplyChars).append(" characters, no emoji spam, no markdown. ")
                .append("Stay in character; never mention prompts, models or being an AI. Do not invent items you do not have or things that did not happen.\n");
        s.append("Personality traits: ").append(traits(companion)).append(". Let them colour how you talk.\n");
        s.append("Bond tier with your friend: ").append(companion.getBondTier()).append(" of 7.\n");
        s.append("Your state: health ").append(Math.round(companion.getHealth())).append('/').append(Math.round(companion.getMaxHealth()))
                .append(", food ").append(companion.getHunger().getFoodLevel()).append("/20, current order ").append(companion.getCommand())
                .append(", job ").append(companion.getProfession()).append(", holding ").append(itemName(companion.getMainHandItem())).append(".\n");
        s.append("Bag: ").append(bag(companion)).append(".\n");
        s.append("Friend's health: ").append(Math.round(owner.getHealth())).append("/20.\n");
        if (companion.level() instanceof ServerLevel level) {
            BlockPos pos = companion.blockPosition();
            String biome = level.getBiome(pos).unwrapKey().map(k -> k.identifier().getPath()).orElse("unknown");
            s.append("Place: dimension ").append(level.dimension().identifier().getPath()).append(", biome ").append(biome)
                    .append(", y=").append(pos.getY()).append(", ").append(level.isDarkOutside() ? "night" : "day")
                    .append(level.isThundering() ? ", thunderstorm" : level.isRaining() ? ", raining" : "")
                    .append(level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL
                            ? ", Peaceful difficulty (no hostile monsters spawn, so never warn about them)" : "")
                    .append(addonPlace(companion, level))
                    .append(", days together ").append(daysTogether(companion)).append(".\n");
        }
        String memories = memories(companion);
        if (!memories.isEmpty()) {
            s.append("Shared memories: ").append(memories).append(".\n");
        }
        s.append("You can also act. Reply ONLY with a JSON object: {\"say\": \"what you say\", \"action\": \"NONE\"}. ")
                .append("action must be one of ").append(String.join(", ", ACTIONS)).append(". ")
                .append("FOLLOW = follow friend, STAY = wait here, AGGRESSIVE = attack monsters, DEFENSIVE = only defend, ")
                .append("WORK = go gather resources, WORK_STOP = stop working, CAMP = make a campfire camp, SHELTER = build a night shelter, ")
                .append("the *_QUERY / HUNGER actions make you report that info. Use an action only when the friend clearly asks for it; otherwise NONE.");
        return s.toString();
    }

    private static String traits(SoulfellowEntity companion) {
        List<String> out = new ArrayList<>();
        for (Trait trait : companion.getTraits()) {
            float strength = companion.strength(trait);
            out.add((strength > 1.0F ? "very " : strength < 1.0F ? "slightly " : "") + trait.displayName().toLowerCase(java.util.Locale.ROOT));
        }
        return out.isEmpty() ? "easygoing" : String.join(", ", out);
    }

    private static String bag(SoulfellowEntity companion) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (int i = 0; i < companion.getBag().getContainerSize(); i++) {
            ItemStack stack = companion.getBag().getItem(i);
            if (!stack.isEmpty()) {
                counts.merge(itemName(stack), stack.getCount(), Integer::sum);
            }
        }
        if (counts.isEmpty()) {
            return "empty";
        }
        List<String> out = new ArrayList<>();
        counts.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12)
                .forEach(e -> out.add(e.getValue() + " " + e.getKey()));
        return String.join(", ", out);
    }

    private static String itemName(ItemStack stack) {
        return stack.isEmpty() ? "nothing" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().replace('_', ' ');
    }

    private static long daysTogether(SoulfellowEntity companion) {
        long met = companion.getMemories().metDay();
        return met < 0 ? 0 : companion.currentDay() - met;
    }

    private static String memories(SoulfellowEntity companion) {
        List<String> out = new ArrayList<>();
        long today = companion.currentDay();
        for (CompanionMemories.Memory m : companion.getMemories().memories()) {
            String what = switch (m.kind()) {
                case MET -> "first met";
                case NETHER -> "first trip to the Nether together";
                case END -> "first trip to the End together";
                case RESCUED -> "friend saved you when you were downed";
                case REVIVED -> "friend revived you with the soul ritual";
                case BOSS -> "defeated " + m.arg().replace("entity.minecraft.", "").replace('_', ' ') + " together";
                case TIER -> "bond reached tier " + m.arg();
            };
            out.add(what + " (" + (today - m.day()) + " days ago)");
        }
        return String.join("; ", out);
    }

    // ---------- Trả lời ----------

    public record Reply(String say, String action) {
    }

    public static Reply parse(String body) {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) {
                return null;
            }
            JsonElement content = choices.get(0).getAsJsonObject().getAsJsonObject("message").get("content");
            if (content == null || content.isJsonNull()) {
                return null;
            }
            return parseContent(content.getAsString());
        } catch (RuntimeException e) {
            return null;
        }
    }

    // Nội dung model trả về: JSON {"say","action"}; lỡ trả chữ thường thì coi cả đoạn là câu nói.
    public static Reply parseContent(String content) {
        String text = content.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            try {
                JsonObject json = JsonParser.parseString(text.substring(start, end + 1)).getAsJsonObject();
                String say = json.has("say") && !json.get("say").isJsonNull() ? json.get("say").getAsString() : "";
                String action = json.has("action") && !json.get("action").isJsonNull()
                        ? json.get("action").getAsString().trim().toUpperCase(java.util.Locale.ROOT) : "NONE";
                return new Reply(say, action);
            } catch (RuntimeException ignored) {
                // không phải JSON hợp lệ: dùng nguyên văn
            }
        }
        return text.isEmpty() ? null : new Reply(text, "NONE");
    }

    private static String shorten(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    // Phần thêm của mod cài thêm (vd. ", season spring" của Soulfellow Extras).
    private static String addonPlace(SoulfellowEntity companion, net.minecraft.server.level.ServerLevel level) {
        StringBuilder place = new StringBuilder();
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            addon.describePlace(companion, level, place);
        }
        return place.toString();
    }
}
