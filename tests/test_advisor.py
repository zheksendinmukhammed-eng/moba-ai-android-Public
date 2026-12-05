from termux.advisor_server import make_hint


def test_low_hp_is_danger():
    r = make_hint({"self_hp": 0.2, "enemy_heroes": 1, "ally_heroes": 1})
    assert r["severity"] == 2 and "отступай" in r["hint"].lower()


def test_outnumbered_is_danger():
    r = make_hint({"self_hp": 0.9, "enemy_heroes": 3, "ally_heroes": 1})
    assert r["severity"] == 2


def test_safe_state_advises_farm():
    r = make_hint({"self_hp": 0.9, "enemy_heroes": 0, "enemies_on_minimap": []})
    assert r["severity"] == 0 and "фарми" in r["hint"].lower()


def test_garbage_state_no_crash():
    r = make_hint({"self_hp": "abc"})
    assert "hint" in r or "error" in r
