package com.mojang.ld22.ai;

import java.util.List;
import java.util.Random;

import com.mojang.ld22.Game;
import com.mojang.ld22.InputHandler;
import com.mojang.ld22.entity.Entity;
import com.mojang.ld22.entity.Mob;
import com.mojang.ld22.entity.Player;
import com.mojang.ld22.level.Level;
import com.mojang.ld22.level.tile.Tile;

/**
 * ИИ-игрок: сам исследует мир, рубит деревья, добывает камень и руду,
 * сражается с монстрами, убегает при низком здоровье, сам стартует игру
 * и возрождается после смерти. Работает, управляя клавишами InputHandler.
 */
public class PlayerAI {
    public boolean enabled = false;

    private static final int MODE_WANDER = 0;
    private static final int MODE_ENTITY = 1;
    private static final int MODE_TILE = 2;

    private static final int SCAN_INTERVAL = 15;
    private static final int ATTACK_INTERVAL = 12;
    private static final int STUCK_LIMIT = 25;
    private static final int CHASE_RADIUS = 6 * 16;
    private static final int SCAN_RADIUS = 8;
    private static final int REACH = 22;

    private final Game game;
    private final Random random = new Random();

    private int mode = MODE_WANDER;
    private Entity targetEntity;
    private int targetX, targetY;
    private Tile targetTileType;
    private int wanderDir = -1;
    private int wanderTicks = 0;
    private int scanTimer = 0;
    private int attackTimer = 0;
    private int stuckTicks = 0;
    private int lastX = -1, lastY = -1;
    private int menuDelay = 0;

    public PlayerAI(Game game) {
        this.game = game;
    }

    public void tick() {
        InputHandler in = game.getInput();
        Player p = game.player;
        if (p == null) return;

        if (!enabled) {
            if (mode != MODE_WANDER || targetEntity != null) resetTargets();
            return;
        }

        if (game.menu != null) {
            releaseAll(in);
            handleMenu(in);
            return;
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

        // 1. Смертельная опасность рядом и мало HP — убегаем
        Entity threat = nearestHostile(p, CHASE_RADIUS);
        if (threat != null && p.health <= p.maxHealth * 2 / 5) {
            flee(in, p, threat);
            return;
        }

        // 2. Монстр рядом — бой
        if (threat != null) {
            mode = MODE_ENTITY;
            targetEntity = threat;
            chaseAndAttack(in, p, threat.x, threat.y);
            return;
        }

        // 3. Ближайший ресурс — дерево/камень/руда
        if (scanTimer == 0) {
            scanTimer = SCAN_INTERVAL;
            scanTileTarget(p);
        }
        if (mode == MODE_TILE && targetTileType != null) {
            int tx = targetX, ty = targetY;
            Tile here = p.level.getTile(tx >> 4, ty >> 4);
            if (here != targetTileType) {
                resetTargets();
            } else {
                int dx = tx - p.x;
                int dy = ty - p.y;
                if (dx * dx + dy * dy <= REACH * REACH) {
                    moveToward(in, p, tx, ty);
                    clickAttack(in);
                } else {
                    moveToward(in, p, tx, ty);
                }
                if (stuckTicks > STUCK_LIMIT * 2) resetTargets();
                return;
            }
        }

        // 4. Исследование
        mode = MODE_WANDER;
        wander(in, p);
    }

    private void handleMenu(InputHandler in) {
        menuDelay++;
        if (menuDelay % 90 == 45) {
            in.attack.toggle(true);
        } else if (menuDelay > 0 && menuDelay % 90 == 0) {
            in.menu.toggle(true);
        }
    }

    private void scanTileTarget(Player p) {
        Level level = p.level;
        int px = p.x >> 4;
        int py = p.y >> 4;
        int best = Integer.MAX_VALUE;
        int bx = -1, by = -1;
        Tile bestType = null;
        for (int dy = -SCAN_RADIUS; dy <= SCAN_RADIUS; dy++) {
            for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
                int x = px + dx;
                int y = py + dy;
                if (x < 0 || y < 0 || x >= level.w || y >= level.h) continue;
                Tile t = level.getTile(x, y);
                if (t != Tile.tree && t != Tile.rock && t != Tile.ironOre
                        && t != Tile.goldOre && t != Tile.gemOre) continue;
                int d = dx * dx + dy * dy;
                if (d < best) {
                    best = d;
                    bx = x;
                    by = y;
                    bestType = t;
                }
            }
        }
        if (bx >= 0) {
            mode = MODE_TILE;
            targetTileType = bestType;
            targetX = bx * 16 + 8;
            targetY = by * 16 + 8;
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

    private void resetTargets() {
        mode = MODE_WANDER;
        targetEntity = null;
        targetTileType = null;
        wanderDir = -1;
        wanderTicks = 0;
        stuckTicks = 0;
    }
}
