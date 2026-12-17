package io.github.foredayner.aibnf.content;

import java.util.Locale;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Kinds of hand-held equipment the AI can model. Each one works like an iron version of a
 * vanilla tool or weapon (damage, speed, mining, durability, enchantments) and looks like the
 * AI's model.
 */
public enum GearKind {
    SWORD("검", Items.IRON_SWORD, Items.IRON_SWORD,
        "anything swung to hit: a sword, katana, greatsword, scythe, sickle, hammer, club, bat, stick, toy sword, "
            + "fish... (this kind only decides sword stats and the swing; the shape is whatever the request says). "
            + "Sword: a grip (0.25-0.35, two-handed 0.4-0.7) around the hand, a guard above it if it has one, then the "
            + "blade straight up, 0.12-0.3 wide (X; a greatsword 0.3-0.6) and 0.04-0.1 thick (Z); 1.0-1.6 long, a "
            + "greatsword 1.8-3.2. Scythe: a long shaft (1.6-2.8) up from the hand; at the top a collar or ornament where a "
            + "big crescent blade starts, sweeping out to one side (+X or -X, 1.0-2.0 long), then tapering and curving "
            + "down to a point. The blade is wide and heavy: 0.25-0.5 at its widest, at least 0.06 thick; build it from "
            + "a chain of 5-8 flat boxes, each turned a little more along the curve (never one thin curve or round pieces); a bright "
            + "metal cutting edge on the inner (lower) side and a darker back. Hammer or club: a shaft with a heavy "
            + "head at the top (a big hammer head 0.6-1.2 wide)."),
    AXE("도끼", Items.IRON_AXE, Items.IRON_AXE,
        "a handle 0.9-1.3 long going up (a great axe 1.6-2.8); near the top a head whose blade sticks out to +X "
            + "(0.25-0.5 wide, a great axe up to 1.2), thin in Z (0.04-0.1), with a curved cutting edge."),
    PICKAXE("곡괭이", Items.IRON_PICKAXE, Items.IRON_PICKAXE,
        "a handle 0.9-1.2 long going up; at the top a head across X in both directions (0.6-0.9 wide), "
            + "its two points curving slightly down."),
    SHOVEL("삽", Items.IRON_SHOVEL, Items.IRON_SHOVEL,
        "a handle 0.9-1.2 long going up; at the top a flat rounded blade (0.25-0.35 wide in X, thin in Z), "
            + "pointing up."),
    HOE("괭이", Items.IRON_HOE, Items.IRON_HOE,
        "a handle 0.9-1.2 long going up; at the top a small flat blade sticking out to +X and bent down."),
    SPEAR("창", Items.IRON_SWORD, Items.TRIDENT,
        "a long thin shaft (1.6-2.4) going up, a pointed head (0.25-0.45 long) on top, maybe a binding or tassel "
            + "under the head."),
    HAMMER("망치", Items.IRON_AXE, Items.MACE,
        "a handle 0.9-1.4 long going up (a war hammer 1.6-2.8); at the top a heavy head across X (0.4-0.7 wide, a "
            + "war hammer 0.8-1.6; 0.2-0.6 tall and deep)."),
    STAFF("지팡이", Items.IRON_SWORD, Items.BLAZE_ROD,
        "a long held thing (a staff, wand, walking stick, umbrella, flag, microphone stand...): a shaft (1.2-2.0) going "
            + "up with whatever sits on top."),

    BOW("활", Items.BOW, Items.BOW,
        "anything that shoots (this kind only decides bow stats and that it shoots; the shape is whatever the request says: "
            + "a bow, crossbow, gun, slingshot, wand, blowpipe, cannon, a fish that spits...). The hand holds it at (0, 0, 0) "
            + "and the shots fly toward -X, so the part they leave from (a muzzle, a tip, the arrow rest) points to -X. "
            + "A bow: the limbs go up and down along Y (tips at about y = +-0.55 to +-0.7) and bend toward +X at the tips "
            + "(x about 0.2-0.35), the string runs between the tips on the +X side, thin in Z (0.04-0.1). A gun or crossbow: "
            + "lying along X with the grip under the hand and the muzzle at x = -0.4 to -0.9. You may also design the "
            + "projectile it shoots between "
            + "ai.arrowStart() and ai.arrowEnd(): the arrow points UP (+Y), fletching at y = 0 to 0.2, shaft up to the head "
            + "at y = 0.6-0.9, centred on x = z = 0, about 0.03-0.08 thick (without it, arrows look normal). The projectile may be "
            + "anything the order says: model it about 0.3-0.9 big, its FRONT UP (+Y = where it flies), x = side to side, "
            + "z = up in flight (so a flat thing - a wave, a shuriken - lies in the x-y plane, thin in z); and say how it flies "
            + "with ai.shot. For waves, shurikens, discs, stars, orbs use ai.shot model instead of pieces. Several shapes shot "
            + "by turns: ai.arrowStart(1) ... ai.arrowStart(8)."),

    // Worn equipment: drawn on the wearer's head or torso and following its movement.
    HELMET("투구", Items.IRON_HELMET, Items.IRON_HELMET, EquipmentSlot.HEAD,
        "anything that covers the whole head: a helmet, a mask, a mascot, animal or character head, a diving helmet, "
            + "a box or pumpkin head... Fitted ones start 0.02-0.06 outside the head box; masks and costume heads may be "
            + "bigger, with eyes, nose and mouth as 3D shapes on the front."),
    HAT("모자", Items.LEATHER_HELMET, Items.LEATHER_HELMET, EquipmentSlot.HEAD,
        "something on or around the top of the head that leaves the face (front, y 0.05-0.4) free: hats, caps, "
            + "crowns, hoods, ears, hair, headphones, glasses pushed up, a halo; mostly from about y = 0.35 up."),
    CHESTPLATE("갑옷", Items.IRON_CHESTPLATE, Items.IRON_CHESTPLATE, EquipmentSlot.CHEST,
        "something worn on the torso: clothes, a jacket, a vest, a costume body, armour, a scarf; "
            + "0.02-0.06 outside the torso box, shoulder parts may stick out to x = +-0.4."),
    BACK("등 장식", Items.LEATHER_CHESTPLATE, Items.ELYTRA, EquipmentSlot.CHEST,
        "something on the back or behind or above the wearer: wings, a backpack, a cape, a shell, a tail, a balloon "
            + "on a string; carried things are held on by straps over the front of the torso."),
    PANTS("바지", Items.IRON_LEGGINGS, Items.LEATHER_LEGGINGS, EquipmentSlot.LEGS,
        "something worn on the legs: trousers, shorts, a skirt, leg armour, greaves, tights, a kilt. Model ONE leg "
            + "(it is copied, mirrored, onto the other leg): fitted parts 0.02-0.06 outside the leg box; a waistband at "
            + "the top (y 0 to 0.12) may reach in to x = -0.15 and out a little; a skirt or kilt flares out to x 0.3 and "
            + "z +-0.3 at its hem."),
    SHOES("신발", Items.IRON_BOOTS, Items.LEATHER_BOOTS, EquipmentSlot.FEET,
        "something worn on the feet: shoes, boots, sneakers, sandals, socks, slippers, skates, fins. Model ONE foot "
            + "(it is copied, mirrored, onto the other one): the sole at y = -0.75 (the bottom of the leg) and a little "
            + "under it (to -0.8), the toe sticking out to the front (-Z, to about -0.25), boots going up the leg (to "
            + "y -0.4 or higher)."),

    // Accessories (charm too): no armour and no vanilla slot; with Curios installed each goes in its own Curios slot.
    GLOVES("장갑", Items.LEATHER, Items.LEATHER, Wear.ARMS, "hands",
        "something worn on the hands: gloves, gauntlets, mittens, claws, boxing gloves, paws. Model ONE arm (it is "
            + "copied, mirrored, onto the other arm): the hand is the bottom of the arm, y -0.75 to -0.5; fitted parts "
            + "0.02-0.06 outside the arm box, a little past its bottom (to -0.8); gauntlets may go up the forearm to "
            + "y -0.3 and claws may stick out below."),
    RING("반지", Items.GOLD_NUGGET, Items.GOLD_NUGGET, Wear.HAND, "ring",
        "a ring worn on one hand (drawn on the right hand; a second ring slot puts it on the left): a thin band "
            + "around the arm box near its bottom (y -0.7 to -0.62), 0.02-0.03 outside it, with a gem, seal or "
            + "ornament on the outer side (+X) or the front (-Z). Small: keep it within 0.25 of the band."),
    BRACELET("팔찌", Items.CHAIN, Items.CHAIN, Wear.HAND, "bracelet",
        "something around one wrist (drawn on the right arm): a bracelet, bangle, wristband, watch, beads, a "
            + "charm chain: a band around the arm box at y -0.6 to -0.48, 0.02-0.04 outside it, with beads, "
            + "charms or a watch face on the outer side (+X) or the front (-Z)."),
    BELT("허리띠", Items.LEAD, Items.LEAD, Wear.TORSO, "belt",
        "something around the waist: a belt, sash, obi, tool belt, holster, sword belt: a band around the bottom "
            + "of the torso (y -0.75 to -0.62), 0.02-0.05 outside it, a buckle or knot on the front (-Z); pouches, "
            + "a sheath, tools or a sash end may hang from it (down to y -1.1)."),
    NECKLACE("목걸이", Items.STRING, Items.AMETHYST_SHARD, Wear.TORSO, "necklace",
        "something around the neck: a necklace, pendant, amulet, chain, collar, medal, bow tie, tie: a thin "
            + "chain over the top of the torso (around y -0.02, from the back +Z round to the front -Z) hanging "
            + "down the front, a pendant or medal on the chest around y -0.2 to -0.4, 0.03-0.06 in front of the "
            + "torso (z about -0.16)."),
    CHARM("부적", Items.PAPER, Items.TOTEM_OF_UNDYING, Wear.TORSO, "charm",
        "a small lucky charm or talisman hanging at the hip: a paper talisman, omamori, totem, clover, "
            + "lucky coin, keychain, plush or bell on a short cord from the waist (the cord from about y -0.7 at the "
            + "front of one hip, x about 0.15, z about -0.17, the charm hanging below it, down to y -1.05); small: "
            + "keep it within 0.3 of the cord.");

    /** Which body part a worn piece is drawn on (and modelled around). */
    public enum Wear {
        HEAD, TORSO, LEGS, FEET,
        /** Both arms: modelled on one arm, drawn mirrored on the other. */
        ARMS,
        /** One hand: modelled on one arm, drawn on the right one (a second Curios slot: the left). */
        HAND;

        static Wear of(EquipmentSlot slot) {
            return switch (slot) {
                case HEAD -> HEAD;
                case LEGS -> LEGS;
                case FEET -> FEET;
                default -> TORSO;
            };
        }

        /** Modelled on one limb, with +X on its outer side. */
        public boolean limb() {
            return this == LEGS || this == FEET || this == ARMS || this == HAND;
        }

        public boolean arm() {
            return this == ARMS || this == HAND;
        }
    }

    /** The armour slot it is worn in, or null for hand-held equipment and accessories. */
    public final EquipmentSlot slot;
    /** The body part it is worn on, or null for hand-held equipment. */
    public final Wear wear;
    /** The Curios slot type it fits (also listed in data/curios/tags/item), or null. */
    public final String curios;

    /** Shown in the UI and the item name. */
    public final String korean;
    /** The vanilla item whose stats and behaviour this kind copies. */
    public final Item base;
    /** Small icon shown on 보관함 entries so you can tell which kind it is. */
    public final Item icon;
    /** Shape guide for the AI. */
    public final String guide;

    GearKind(String korean, Item base, Item icon, String guide) {
        this(korean, base, icon, null, null, null, guide);
    }

    GearKind(String korean, Item base, Item icon, EquipmentSlot slot, String guide) {
        this(korean, base, icon, slot, Wear.of(slot), null, guide);
    }

    GearKind(String korean, Item base, Item icon, Wear wear, String curios, String guide) {
        this(korean, base, icon, null, wear, curios, guide);
    }

    GearKind(String korean, Item base, Item icon, EquipmentSlot slot, Wear wear, String curios, String guide) {
        this.korean = korean;
        this.base = base;
        this.icon = icon;
        this.slot = slot;
        this.wear = wear;
        this.curios = curios;
        this.guide = guide;
    }

    /** Worn on the body (armour or accessory) rather than held. */
    public boolean worn() {
        return wear != null;
    }

    /** Worn only in a Curios slot (no armour slot). */
    public boolean accessory() {
        return wear != null && slot == null;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static GearKind of(String id) {
        if (id != null) {
            for (GearKind kind : values()) {
                if (kind.id().equalsIgnoreCase(id.trim())) {
                    return kind;
                }
            }
        }
        return SWORD;
    }
}
