"""Геометрия карты: линии (lane), точки башен, движение по маршруту."""
import math


def polyline_length(points):
    total = 0.0
    for i in range(len(points) - 1):
        total += math.dist(points[i], points[i + 1])
    return total


def point_at_fraction(points, f):
    """Точка на полилинии на доле f (0..1) от начала."""
    f = min(max(f, 0.0), 1.0)
    total = polyline_length(points)
    want = total * f
    acc = 0.0
    for i in range(len(points) - 1):
        seg = math.dist(points[i], points[i + 1])
        if acc + seg >= want or i == len(points) - 2:
            t = 0.0 if seg < 1e-9 else (want - acc) / seg
            t = min(max(t, 0.0), 1.0)
            return (
                points[i][0] + (points[i + 1][0] - points[i][0]) * t,
                points[i][1] + (points[i + 1][1] - points[i][1]) * t,
            )
        acc += seg
    return points[-1]


def next_waypoint(points, idx):
    """Следующая точка маршрута; возвращает (точка, новый_idx)."""
    if idx >= len(points) - 1:
        return points[-1], idx
    return points[idx + 1], idx + 1


class MapGeometry:
    """Карта: базы, три линии, позиции башен для обеих команд."""

    def __init__(self, rules):
        self.rules = rules
        self.size = rules["map_size"]
        self.lanes = {name: [tuple(p) for p in pts] for name, pts in rules["lanes"].items()}
        self.bases = {team: tuple(p) for team, p in rules["bases"].items()}

    def reverse(self, points):
        return list(reversed(points))

    def tower_positions(self, lane):
        """Позиции башен: (team, pos, is_base). Голубые — в начале линии, красные — в конце."""
        pts = self.lanes[lane]
        blue_pts = pts
        red_pts = self.reverse(pts)
        out = []
        n = self.rules["towers_per_lane"]
        fracs = [0.18 + 0.22 * i for i in range(n)]
        for f in fracs:
            out.append(("blue", point_at_fraction(blue_pts, f), False))
        for f in fracs:
            out.append(("red", point_at_fraction(red_pts, f), False))
        return out

    def base_tower_pos(self, team):
        bx, by = self.bases[team]
        ox = -4.0 if team == "blue" else 4.0
        return (bx + ox, by - ox)

    def enemy_base(self, team):
        return self.bases["red"] if team == "blue" else self.bases["blue"]

    def own_base(self, team):
        return self.bases[team]

    def spawn_pos(self, team, lane):
        return self.bases[team]
