package net.spell_engine.api.spell;

import java.util.List;
import net.spell_power.api.SpellSchool;

public class Spell {
    public SpellSchool school;
    public float range = 50;
    public int tier = 1;
    public Type type = Type.ACTIVE;
    public enum Type { ACTIVE, PASSIVE, MODIFIER }
    public Active active;
    public static class Active {
        public Cast cast = new Cast();
        public static class Cast {
            public Type type = Type.STANDARD;
            public enum Type { STANDARD, CHANNEL, CHARGE }
        }
    }
    public Target target = new Target();
    public static class Target {
        public Type type = Type.CASTER;
        public enum Type { NONE, CASTER, AIM, BEAM, AREA, FROM_TRIGGER }
        public int cap = 0;
    }
    public Delivery deliver = new Delivery();
    public static class Delivery {
        public Type type = Type.DIRECT;
        public enum Type { DIRECT, PROJECTILE, METEOR, CLOUD, SHOOT_ARROW, AFFECT_ARROW, MELEE, STASH_EFFECT, CUSTOM }
    }
    public List<Impact> impacts = List.of();
    public Cost cost = new Cost();
    public static class Cost {
        public Item item;
        public static class Item {
            public String id;
            public int amount = 1;
            public boolean consume = true;
        }
    }
    public static class Impact {
    }
}
