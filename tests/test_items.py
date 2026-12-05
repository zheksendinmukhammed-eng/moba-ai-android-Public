from mobai.sim import Game
from mobai.sim.items import choose_item
from mobai.rules import RULES


def test_build_order_respected():
    g = Game(seed=1, heroes_per_team=3)
    h = g.ai_hero
    h.gold = 5000
    bought = []
    for _ in range(5):
        item = choose_item(g, h)
        assert item is not None
        h.apply_item(item)
        bought.append(item["name"])
    expected = RULES["builds"][h.role]
    assert bought == expected


def test_no_item_without_gold():
    g = Game(seed=1, heroes_per_team=3)
    h = g.ai_hero
    h.gold = 10
    h.items = list(RULES["builds"][h.role])
    item = choose_item(g, h)
    assert item is None or item["cost"] > h.gold


def test_adaptive_penetration():
    g = Game(seed=1, heroes_per_team=3)
    h = next(x for x in g.heroes if x.role == "marksman" and x.team == "blue")
    for e in g.heroes:
        if e.team != h.team:
            e.armor = 60.0
    item = choose_item(g, h)
    assert item is not None and item["name"] == "Пронзающий клинок"
