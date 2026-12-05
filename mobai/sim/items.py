"""Быстрый адаптивный магазин: сборки по ролям + реакция на состав противника."""
from ..rules import RULES

SHOP = {item["name"]: item for item in RULES["shop"]}
ROLES = ("tank", "mage", "marksman", "assassin", "support")


def enemy_composition(game, hero):
    counts = {r: 0 for r in ROLES}
    for e in game.heroes:
        if e.team != hero.team:
            counts[e.role] += 1
    return counts


def enemy_avg_armor(game, hero):
    enemies = [h for h in game.heroes if h.team != hero.team]
    if not enemies:
        return 0.0
    return sum(h.armor for h in enemies) / len(enemies)


def choose_item(game, hero):
    """Возвращает предмет для покупки с учётом роли и противников (или None)."""
    owned = set(hero.items)
    build = RULES["builds"][hero.role]
    comp = enemy_composition(game, hero)

    if hero.role in ("marksman", "assassin") and enemy_avg_armor(game, hero) >= 40 \
            and "Пронзающий клинок" not in owned:
        return SHOP["Пронзающий клинок"]

    if comp["assassin"] >= 2 and hero.armor < 30 and "Титановый доспех" not in owned:
        return SHOP["Титановый доспех"]

    if comp["mage"] >= 2 and hero.magic_resist < 35 and "Мистический плащ" not in owned:
        return SHOP["Мистический плащ"]

    if hero.deaths >= 3 and hero.armor + hero.magic_resist < 40 \
            and "Аegis стража" not in owned:
        return SHOP["Аegis стража"]

    for name in build:
        if name not in owned:
            return SHOP[name]
    for name, item in SHOP.items():
        if name not in owned and item["cost"] <= hero.gold:
            return item
    return None


def can_buy(game, hero):
    item = choose_item(game, hero)
    return item is not None and item["cost"] <= hero.gold
