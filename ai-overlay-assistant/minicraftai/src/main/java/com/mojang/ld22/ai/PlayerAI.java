package com.mojang.ld22.ai;

import java.util.List;
import java.util.Random;

import com.mojang.ld22.Game;
import com.mojang.ld22.InputHandler;
import com.mojang.ld22.entity.AirWizard;
import com.mojang.ld22.entity.Chest;
import com.mojang.ld22.entity.Entity;
import com.mojang.ld22.entity.Furnace;
import com.mojang.ld22.entity.Furniture;
import com.mojang.ld22.item.FurnitureItem;
import com.mojang.ld22.entity.Inventory;
import com.mojang.ld22.entity.Mob;
import com.mojang.ld22.entity.Player;
import com.mojang.ld22.entity.Workbench;
import com.mojang.ld22.entity.Anvil;
import com.mojang.ld22.item.ResourceItem;
import com.mojang.ld22.item.ToolItem;
import com.mojang.ld22.item.ToolType;
import com.mojang.ld22.item.resource.Resource;
import com.mojang.ld22.level.Level;
import com.mojang.ld22.level.tile.Tile;

/**
 * ИИ-игрок с полным прохождением:
 * дерево -> камень -> база (верстак, сундук, печь) -> каменные инструменты ->
 * спуск за железом -> слитки -> наковальня и железные инструменты ->
 * золото -> самоцветы -> алмазный меч -> наверх -> небо -> убийство Аэро-Волшебника.
 * Параллельно всегда: бой с монстрами, побег при низком HP, автопоедание еды.
 */
public class PlayerAI {
    public boolean enabled = false;

    // Фазы прохождения
    private static final int Q_WOOD = 0;
    private static final int Q_STONE = 1;
    private static final int Q_BASE = 2;
    private static final int Q_TOOLS1 = 3;
    private static final int Q_TO_IRON = 4;
    private static final int Q_IRON = 5;
    private static final int Q_TO_GOLD = 6;
    private static final int Q_GOLD = 7;
    private static final int Q_TO_GEM = 8;
    private static final int Q_GEM = 9;
    private static final int Q_TO_SURFACE = 10;
    private static final int Q_TO_SKY = 11;
    private static final int Q_BOSS = 12;
    private static final int Q_DONE = 13;

    public static final String[] QUEST_NAMES = {
            "AI: chop wood", "AI: mine stone", "AI: build base", "AI: stone tools",
            "AI: go down", "AI: mine iron", "AI: go deeper", "AI: mine gold",
            "AI: deepest level", "AI: mine gems", "AI: go up", "AI: to the sky",
            "AI: BOSS FIGHT", "AI: GAME BEATEN!"
    };

    private static final int SCAN_INTERVAL = 15;
    private static final int ATTACK_INTERVAL = 12;
    private static final int STUCK_LIMIT = 25;
    private static final int CHASE_RADIUS = 6 * 16;
    private static final int SCAN_RADIUS = 9;
    private static final int REACH = 22;

    private final Game game;
    private final Random random = new Random();

    private int quest = Q_WOOD;
    private boolean questResetPending = false;

    private Entity targetEntity;
    private int targetX, targetY;
    private Tile targetTileType;
    private int stairsTimer = 0;
    private int wanderDir = -1;
    private int wanderTicks = 0;
    private int scanTimer = 0;
    private int stairsScanTimer = 0;
    private int attackTimer = 0;
    private int stuckTicks = 0;
    private int lastX = -1, lastY = -1;
    private int menuDelay = 0;
    private int lastLevelIndex = -1;

    public PlayerAI(Game game) {
        this.game = game;
    }

    public String questName() {
        return QUEST_NAMES[quest];
    }

    private void resetTargets() {
        targetEntity = null;
        targetTileType = null;
        targetX = -1;
        targetY = -1;
        wanderDir = -1;
        wanderTicks = 0;
        stuckTicks = 0;
    }

    private void resetQuest() {
        quest = Q_WOOD;
        resetTargets();
        lastLevelIndex = -1;
    }

    private int count(Resource r) {
        Player p = game.player;
        if (p == null) return 0;
        return p.inventory.count(new ResourceItem(r));
    }

    private boolean take(Resource r, int n) {
        return game.player.inventory.removeResource(r, n);
    }

    private void give(Resource r, int n) {
        game.player.inventory.add(new ResourceItem(r, n));
    }

    public void tick() {
        InputHandler in = game.getInput();
        Player p = game.player;
        if (p == null) return;

        if (game.getLevelIndex() != lastLevelIndex) {
            lastLevelIndex = game.getLevelIndex();
            resetTargets();
        }

        if (!enabled) {
            return;
        }

        if (game.menu != null) {
            releaseAll(in);
            handleMenu(in);
            return;
        }
        if (questResetPending) {
            questResetPending = false;
            resetQuest();
        }
        menuDelay = 0;

        if (attackTimer > 0) attackTimer--;

        if (lastX == p.x && lastY == p.y) {
            stuckTicks++;
        } else {
            stuckTicks = 0;
            lastX = p.x;
            lastY = p.y;
        }
        if (scanTimer > 0) scanTimer--;
        if (stairsScanTimer > 0) stairsScanTimer--;
        if (stairsTimer > 0) stairsTimer--;

        ensureEquipped(p);
        autoEat(p);

        // --- Выживание важнее квестов ---
        Entity threat = nearestHostile(p, CHASE_RADIUS);
        if (threat != null && !(threat instanceof AirWizard) && p.health <= p.maxHealth * 2 / 5) {
            flee(in, p, threat);
            return;
        }
        if (threat != null && !(threat instanceof AirWizard)) {
            chaseAndAttack(in, p, threat.x, threat.y);
            return;
        }

        // --- Прохождение ---
        runQuest(in, p);
    }

    private void runQuest(InputHandler in, Player p) {
        switch (quest) {
            case Q_WOOD:
                if (count(Resource.wood) >= 80) { quest = Q_STONE; resetTargets(); return; }
                gatherTile(in, p, Tile.tree);
                break;
            case Q_STONE:
                if (count(Resource.stone) >= 80) { quest = Q_BASE; resetTargets(); return; }
                gatherTile(in, p, Tile.rock);
                break;
            case Q_BASE:
                if (buildBase(p)) { quest = Q_TOOLS1; resetTargets(); return; }
                break;
            case Q_TOOLS1:
                if (craftStoneTools()) { quest = Q_TO_IRON; resetTargets(); return; }
                walkToBaseFurniture(in, p, Workbench.class);
                break;
            case Q_TO_IRON:
                if (game.getLevelIndex() == 2) { quest = Q_IRON; resetTargets(); return; }
                gotoStairs(in, p, false);
                break;
            case Q_IRON:
                if (!needsTool(ToolType.sword, 2) && !needsTool(ToolType.pickaxe, 2)
                        && count(Resource.ironIngot) >= 5) {
                    quest = Q_TO_GOLD; resetTargets(); return;
                }
                if (needsTool(ToolType.sword, 2) && count(Resource.ironIngot) >= 5
                        && count(Resource.wood) >= 5) {
                    take(Resource.wood, 5); take(Resource.ironIngot, 5);
                    p.inventory.add(new ToolItem(ToolType.sword, 2));
                    return;
                }
                if (needsTool(ToolType.pickaxe, 2) && count(Resource.ironIngot) >= 5
                        && count(Resource.wood) >= 5) {
                    take(Resource.wood, 5); take(Resource.ironIngot, 5);
                    p.inventory.add(new ToolItem(ToolType.pickaxe, 2));
                    return;
                }
                if (count(Resource.ironOre) >= 4 && count(Resource.coal) >= 1
                        && count(Resource.ironIngot) < 15 && hasFurnitureNear(p, Furnace.class, 4)) {
                    take(Resource.ironOre, 4);
                    take(Resource.coal, 1);
                    give(Resource.ironIngot, 1);
                    return;
                }
                if (count(Resource.ironOre) >= 20 && count(Resource.coal) >= 10
                        && !hasFurnitureNear(p, Furnace.class, 4)) {
                    placeFurniture(p, new Furnace(), Resource.stone, 20);
                    return;
                }
                gatherTile(in, p, Tile.ironOre);
                if (count(Resource.coal) < 20 && random.nextInt(3) == 0) {
                    gatherTile(in, p, Tile.rock);
                }
                break;
            case Q_TO_GOLD:
                if (game.getLevelIndex() == 1) { quest = Q_GOLD; resetTargets(); return; }
                gotoStairs(in, p, false);
                break;
            case Q_GOLD:
                if (!needsTool(ToolType.sword, 3) && !needsTool(ToolType.pickaxe, 3)) {
                    quest = Q_TO_GEM; resetTargets(); return;
                }
                if (needsTool(ToolType.sword, 3) && count(Resource.goldIngot) >= 5
                        && count(Resource.wood) >= 5) {
                    take(Resource.wood, 5); take(Resource.goldIngot, 5);
                    p.inventory.add(new ToolItem(ToolType.sword, 3));
                    return;
                }
                if (needsTool(ToolType.pickaxe, 3) && count(Resource.goldIngot) >= 5
                        && count(Resource.wood) >= 5) {
                    take(Resource.wood, 5); take(Resource.goldIngot, 5);
                    p.inventory.add(new ToolItem(ToolType.pickaxe, 3));
                    return;
                }
                if (count(Resource.goldOre) >= 4 && count(Resource.coal) >= 1
                        && count(Resource.goldIngot) < 10 && hasFurnitureNear(p, Furnace.class, 4)) {
                    take(Resource.goldOre, 4);
                    take(Resource.coal, 1);
                    give(Resource.goldIngot, 1);
                    return;
                }
                if (count(Resource.goldOre) >= 20 && count(Resource.coal) >= 10
                        && !hasFurnitureNear(p, Furnace.class, 4)) {
                    placeFurniture(p, new Furnace(), Resource.stone, 20);
                    return;
                }
                gatherTile(in, p, Tile.goldOre);
                if (count(Resource.coal) < 20 && random.nextInt(3) == 0) {
                    gatherTile(in, p, Tile.rock);
                }
                break;
            case Q_TO_GEM:
                if (game.getLevelIndex() == 0) { quest = Q_GEM; resetTargets(); return; }
                gotoStairs(in, p, false);
                break;
            case Q_GEM:
                if (count(Resource.gem) >= 50) { quest = Q_TO_SURFACE; resetTargets(); return; }
                gatherTile(in, p, Tile.gemOre);
                break;
            case Q_TO_SURFACE:
                if (game.getLevelIndex() == 3) {
                    if (needsTool(ToolType.sword, 4) && count(Resource.gem) >= 50) {
                        if (!hasFurnitureNear(p, Anvil.class, 5)) {
                            if (count(Resource.ironIngot) >= 5) {
                                placeFurniture(p, new Anvil(), Resource.ironIngot, 5);
                            } else {
                                wander(in, p);
                            }
                            return;
                        }
                        take(Resource.wood, 5); take(Resource.gem, 50);
                        p.inventory.add(new ToolItem(ToolType.sword, 4));
                        resetTargets();
                        return;
                    }
                    quest = Q_TO_SKY; resetTargets(); return;
                }
                gotoStairs(in, p, true);
                break;
            case Q_TO_SKY:
                if (game.getLevelIndex() == 4) { quest = Q_BOSS; resetTargets(); return; }
                gotoStairs(in, p, true);
                break;
            case Q_BOSS:
                fightBoss(in, p);
                break;
            default:
                wander(in, p);
                break;
        }
    }

    private void gatherTile(InputHandler in, Player p, Tile type) {
        if (scanTimer == 0 || targetTileType == null || targetTileType != type) {
            scanTimer = SCAN_INTERVAL;
            scanTileTarget(p, type);
        }
        if (targetTileType == type) {
            Tile here = p.level.getTile(targetX >> 4, targetY >> 4);
            if (here != type) {
                targetTileType = null;
                return;
            }
            int dx = targetX - p.x;
            int dy = targetY - p.y;
            if (dx * dx + dy * dy <= REACH * REACH) {
                moveToward(in, p, targetX, targetY);
                clickAttack(in);
            } else {
                moveToward(in, p, targetX, targetY);
            }
            if (stuckTicks > STUCK_LIMIT * 4) targetTileType = null;
        } else {
            wander(in, p);
        }
    }

    private void scanTileTarget(Player p, Tile type) {
        Level level = p.level;
        int px = p.x >> 4;
        int py = p.y >> 4;
        int best = Integer.MAX_VALUE;
        int bx = -1, by = -1;
        for (int dy = -SCAN_RADIUS; dy <= SCAN_RADIUS; dy++) {
            for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
                int x = px + dx;
                int y = py + dy;
                if (x < 1 || y < 1 || x >= level.w - 1 || y >= level.h - 1) continue;
                if (level.getTile(x, y) != type) continue;
                int d = dx * dx + dy * dy;
                if (d < best) {
                    best = d;
                    bx = x;
                    by = y;
                }
            }
        }
        if (bx >= 0) {
            targetTileType = type;
            targetX = bx * 16 + 8;
            targetY = by * 16 + 8;
        }
    }

    private void gotoStairs(InputHandler in, Player p, boolean up) {
        if (stairsTimer > 0) {
            wander(in, p);
            return;
        }
        Tile want = up ? Tile.stairsUp : Tile.stairsDown;
        if (stairsScanTimer == 0 || targetTileType != want) {
            stairsScanTimer = 60;
            findStairs(p, want);
        }
        if (targetTileType == want) {
            int dx = targetX - p.x;
            int dy = targetY - p.y;
            if (dx * dx + dy * dy <= 4 * 4) {
                releaseAll(in);
            } else {
                moveToward(in, p, targetX, targetY);
            }
            if (stuckTicks > 150) {
                stairsTimer = 600;
                targetTileType = null;
            }
        } else {
            wander(in, p);
        }
    }

    private void findStairs(Player p, Tile want) {
        Level level = p.level;
        int px = p.x >> 4;
        int py = p.y >> 4;
        int best = Integer.MAX_VALUE;
        int bx = -1, by = -1;
        for (int y = 1; y < level.h - 1; y++) {
            for (int x = 1; x < level.w - 1; x++) {
                if (level.getTile(x, y) != want) continue;
                int dx = x - px;
                int dy = y - py;
                int d = dx * dx + dy * dy;
                if (d < best) {
                    best = d;
                    bx = x;
                    by = y;
                }
            }
        }
        if (bx >= 0) {
            targetTileType = want;
            targetX = bx * 16 + 8;
            targetY = by * 16 + 8;
        }
    }

    private boolean buildBase(Player p) {
        // Верстак: из инвентаря (игрок начинает с ним) или крафт за 20 дерева
        if (!hasFurnitureNear(p, Workbench.class, 5)) {
            if (placeFromInventory(p, Workbench.class)) return false;
            if (count(Resource.wood) >= 20) {
                placeFurniture(p, new Workbench(), Resource.wood, 20);
            }
            return false;
        }
        if (!hasFurnitureNear(p, Chest.class, 5)) {
            if (count(Resource.wood) >= 20) placeFurniture(p, new Chest(), Resource.wood, 20);
            return false;
        }
        return true;
    }

    private boolean craftStoneTools() {
        Player p = game.player;
        if (needsTool(ToolType.sword, 1)) {
            if (count(Resource.wood) >= 5 && count(Resource.stone) >= 5) {
                take(Resource.wood, 5); take(Resource.stone, 5);
                p.inventory.add(new ToolItem(ToolType.sword, 1));
            }
            return false;
        }
        if (needsTool(ToolType.pickaxe, 1)) {
            if (count(Resource.wood) >= 5 && count(Resource.stone) >= 5) {
                take(Resource.wood, 5); take(Resource.stone, 5);
                p.inventory.add(new ToolItem(ToolType.pickaxe, 1));
            }
            return false;
        }
        if (needsTool(ToolType.axe, 1)) {
            if (count(Resource.wood) >= 5 && count(Resource.stone) >= 5) {
                take(Resource.wood, 5); take(Resource.stone, 5);
                p.inventory.add(new ToolItem(ToolType.axe, 1));
            }
            return false;
        }
        return true;
    }

    private boolean needsTool(ToolType type, int level) {
        Inventory inv = game.player.inventory;
        for (int i = 0; i < inv.items.size(); i++) {
            if (inv.items.get(i) instanceof ToolItem) {
                ToolItem t = (ToolItem) inv.items.get(i);
                if (t.type == type && t.level >= level) return false;
            }
        }
        return true;
    }

    private boolean placeFromInventory(Player p, Class<? extends Furniture> cls) {
        Inventory inv = p.inventory;
        for (int i = 0; i < inv.items.size(); i++) {
            if (inv.items.get(i) instanceof FurnitureItem) {
                FurnitureItem fi = (FurnitureItem) inv.items.get(i);
                if (cls.isInstance(fi.furniture)) {
                    inv.items.remove(i);
                    placeFurniture(p, spawnOf(cls), null, 0);
                    return true;
                }
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private Furniture spawnOf(Class<? extends Furniture> cls) {
        try {
            return cls.newInstance();
        } catch (Exception e) {
            return new Workbench();
        }
    }

    private void placeFurniture(Player p, Furniture f, Resource cost, int costN) {
        if (cost != null && count(cost) < costN) return;
        Level level = p.level;
        int[] dirs = {0, 1, 2, 3};
        for (int k = 0; k < dirs.length; k++) {
            int d = dirs[k];
            int tx = (p.x >> 4) + (d == 3 ? 1 : d == 2 ? -1 : 0);
            int ty = (p.y >> 4) + (d == 0 ? 1 : d == 1 ? -1 : 0);
            if (tx < 1 || ty < 1 || tx >= level.w - 1 || ty >= level.h - 1) continue;
            Tile t = level.getTile(tx, ty);
            if (!walkable(t) || t == Tile.stairsDown || t == Tile.stairsUp) continue;
            boolean occupied = false;
            List<Entity> es = level.getEntities(tx * 16, ty * 16, tx * 16 + 16, ty * 16 + 16);
            for (int i = 0; i < es.size(); i++) {
                if (es.get(i) instanceof Furniture) occupied = true;
            }
            if (occupied) continue;
            f.x = tx * 16 + 8;
            f.y = ty * 16 + 8;
            level.add(f);
            if (cost != null) take(cost, costN);
            return;
        }
    }

    private boolean hasFurnitureNear(Player p, Class<? extends Furniture> cls, int tileR) {
        Level level = p.level;
        int px = p.x >> 4;
        int py = p.y >> 4;
        for (int dy = -tileR; dy <= tileR; dy++) {
            for (int dx = -tileR; dx <= tileR; dx++) {
                int x = px + dx;
                int y = py + dy;
                if (x < 0 || y < 0 || x >= level.w || y >= level.h) continue;
                List<Entity> es = level.getEntities(x * 16, y * 16, x * 16 + 16, y * 16 + 16);
                for (int i = 0; i < es.size(); i++) {
                    if (cls.isInstance(es.get(i))) return true;
                }
            }
        }
        return false;
    }

    private void walkToBaseFurniture(InputHandler in, Player p, Class<? extends Furniture> cls) {
        if (!hasFurnitureNear(p, cls, 4)) {
            wander(in, p);
            return;
        }
        releaseAll(in);
    }

    private void fightBoss(InputHandler in, Player p) {
        if (game.hasWon) {
            quest = Q_DONE;
            return;
        }
        AirWizard wizard = findWizard(p);
        if (wizard == null) {
            wander(in, p);
            return;
        }
        int dx = wizard.x - p.x;
        int dy = wizard.y - p.y;
        int d2 = dx * dx + dy * dy;
        if (d2 <= (REACH + 10) * (REACH + 10)) {
            releaseAll(in);
            clickAttack(in);
        } else {
            moveToward(in, p, wizard.x, wizard.y);
            if (attackTimer == 0 && stuckTicks > STUCK_LIMIT) clickAttack(in);
        }
    }

    private AirWizard findWizard(Player p) {
        List<Entity> es = p.level.entities;
        for (int i = 0; i < es.size(); i++) {
            if (es.get(i) instanceof AirWizard) return (AirWizard) es.get(i);
        }
        return null;
    }

    private void ensureEquipped(Player p) {
        ToolItem best = null;
        Inventory inv = p.inventory;
        for (int i = 0; i < inv.items.size(); i++) {
            if (inv.items.get(i) instanceof ToolItem) {
                ToolItem t = (ToolItem) inv.items.get(i);
                if (t.type == ToolType.sword) {
                    if (best == null || t.level > best.level) best = t;
                }
            }
        }
        if (best != null) {
            if (!(p.activeItem instanceof ToolItem)
                    || ((ToolItem) p.activeItem).type != ToolType.sword
                    || ((ToolItem) p.activeItem).level < best.level) {
                p.activeItem = best;
            }
        }
    }

    private void autoEat(Player p) {
        if (p.health > p.maxHealth - 3) return;
        if (count(Resource.bread) > 0) {
            take(Resource.bread, 1);
            p.health = Math.min(p.maxHealth, p.health + 2);
        } else if (count(Resource.apple) > 0) {
            take(Resource.apple, 1);
            p.health = Math.min(p.maxHealth, p.health + 1);
        }
    }

    private void handleMenu(InputHandler in) {
        menuDelay++;
        if (game.menu instanceof com.mojang.ld22.screen.TitleMenu) {
            questResetPending = true;
        }
        if (game.menu instanceof com.mojang.ld22.screen.WonMenu) {
            quest = Q_DONE;
        }
        if (menuDelay % 90 == 45) {
            in.attack.toggle(true);
        } else if (menuDelay > 0 && menuDelay % 90 == 0) {
            in.menu.toggle(true);
        }
    }

    private void wander(InputHandler in, Player p) {
        if (wanderTicks <= 0 || wanderDir < 0 || stuckTicks > STUCK_LIMIT) {
            pickWanderDir(p);
            stuckTicks = 0;
        }
        wanderTicks--;
        releaseAll(in);
        if (wanderDir == 0) in.down.down = true;
        else if (wanderDir == 1) in.up.down = true;
        else if (wanderDir == 2) in.left.down = true;
        else if (wanderDir == 3) in.right.down = true;
        if (stuckTicks == STUCK_LIMIT) clickAttack(in);
    }

    private void pickWanderDir(Player p) {
        Level level = p.level;
        int px = p.x >> 4;
        int py = p.y >> 4;
        for (int attempt = 0; attempt < 8; attempt++) {
            int d = random.nextInt(4);
            int nx = px + (d == 3 ? 1 : d == 2 ? -1 : 0);
            int ny = py + (d == 0 ? 1 : d == 1 ? -1 : 0);
            if (nx < 1 || ny < 1 || nx >= level.w - 1 || ny >= level.h - 1) continue;
            Tile t = level.getTile(nx, ny);
            if (walkable(t)) {
                wanderDir = d;
                wanderTicks = 40 + random.nextInt(60);
                return;
            }
        }
        wanderDir = random.nextInt(4);
        wanderTicks = 30;
    }

    private static boolean walkable(Tile t) {
        return t == Tile.grass || t == Tile.dirt || t == Tile.sand || t == Tile.flower
                || t == Tile.farmland || t == Tile.wheat || t == Tile.treeSapling
                || t == Tile.cactusSapling || t == Tile.stairsUp || t == Tile.stairsDown
                || t == Tile.water || t == Tile.hole;
    }

    private void chaseAndAttack(InputHandler in, Player p, int tx, int ty) {
        int dx = tx - p.x;
        int dy = ty - p.y;
        if (dx * dx + dy * dy <= REACH * REACH) {
            releaseAll(in);
            clickAttack(in);
        } else {
            moveToward(in, p, tx, ty);
            if (attackTimer == 0 && stuckTicks > STUCK_LIMIT) clickAttack(in);
        }
        if (stuckTicks > STUCK_LIMIT * 3) {
            resetTargets();
            stuckTicks = 0;
        }
    }

    private void flee(InputHandler in, Player p, Entity threat) {
        int dx = p.x - threat.x;
        int dy = p.y - threat.y;
        releaseAll(in);
        if (Math.abs(dx) > 2) {
            if (dx > 0) in.right.down = true;
            else in.left.down = true;
        }
        if (Math.abs(dy) > 2) {
            if (dy > 0) in.down.down = true;
            else in.up.down = true;
        }
        if (Math.abs(dx) <= 2 && Math.abs(dy) <= 2) {
            in.down.down = true;
        }
    }

    private void moveToward(InputHandler in, Player p, int tx, int ty) {
        releaseAll(in);
        int dx = tx - p.x;
        int dy = ty - p.y;
        if (Math.abs(dx) > 3) {
            if (dx > 0) in.right.down = true;
            else in.left.down = true;
        }
        if (Math.abs(dy) > 3) {
            if (dy > 0) in.down.down = true;
            else in.up.down = true;
        }
    }

    private void clickAttack(InputHandler in) {
        if (attackTimer > 0) return;
        attackTimer = ATTACK_INTERVAL;
        in.attack.toggle(true);
    }

    private void releaseAll(InputHandler in) {
        in.up.down = false;
        in.down.down = false;
        in.left.down = false;
        in.right.down = false;
    }

    private Entity nearestHostile(Player p, int radius) {
        List<Entity> entities = p.level.entities;
        Entity best = null;
        int bestD = radius * radius;
        for (int i = 0; i < entities.size(); i++) {
            Entity e = entities.get(i);
            if (!(e instanceof Mob) || e instanceof Player) continue;
            int dx = e.x - p.x;
            int dy = e.y - p.y;
            int d = dx * dx + dy * dy;
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }
}
