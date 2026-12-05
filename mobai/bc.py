"""Имитационное обучение (Behavioral Cloning) на примерах эксперт-бота.

Собирает траектории эксперта для ВСЕХ героев (обе команды, все роли),
добавляет эпсилон-шум для разнообразия состояний и обучает MLP-классификатор.
"""
import argparse
import os
import random

import numpy as np

from .features import N_ACTIONS, OBS_DIM, encode
from .nn import MLP
from .rules import RULES
from .sim import Game


def collect_episodes(episodes, noise=0.08, seed=0, heroes_per_team=3,
                     episode_ticks=None, log=True):
    """Сбор (наблюдение, действие эксперта). В каждом эпизоде «игроком»
    становится случайный герой — данные покрывают все роли и обе команды."""
    from .bot import expert_action

    X, Y = [], []
    rng = random.Random(seed)
    for ep in range(episodes):
        g = Game(seed=seed + ep, heroes_per_team=heroes_per_team,
                 episode_ticks=episode_ticks)
        hero = rng.choice(g.heroes)
        g.ai_hero = hero
        while not g.done:
            a = expert_action(g, hero)
            X.append(encode(g, hero))
            Y.append(a)
            if rng.random() < noise:
                g.step(rng.randrange(N_ACTIONS))
            else:
                g.step(a)
            g.pop_reward()
        if log and (ep + 1) % 10 == 0:
            print(f"  эпизод {ep + 1}/{episodes}, примеров {len(X)}")
    return np.asarray(X, dtype=np.float32), np.asarray(Y, dtype=np.int64)


def train(X, Y, hidden=(128, 128), epochs=8, batch=256, lr=1e-3, seed=0,
          val_frac=0.1):
    n = len(X)
    idx = np.random.default_rng(seed).permutation(n)
    n_val = max(1, int(n * val_frac))
    val_idx, tr_idx = idx[:n_val], idx[n_val:]
    X_tr, Y_tr = X[tr_idx], Y[tr_idx]
    X_val, Y_val = X[val_idx], Y[val_idx]
    net = MLP([OBS_DIM, *hidden, N_ACTIONS], seed=seed, lr=lr)
    Y_onehot = np.eye(N_ACTIONS, dtype=np.float32)[Y_tr]
    best_acc, best_epoch = 0.0, 0
    for epoch in range(epochs):
        order = np.random.default_rng(seed + epoch).permutation(len(X_tr))
        losses = []
        for i in range(0, len(order), batch):
            sel = order[i:i + batch]
            losses.append(net.train_batch(X_tr[sel], Y_onehot[sel], kind="ce"))
        pred = net.predict_proba(X_val).argmax(axis=1)
        acc = float((pred == Y_val).mean())
        print(f"  эпоха {epoch + 1}/{epochs}: loss={np.mean(losses):.4f} "
              f"val_acc={acc:.3f}")
        if acc >= best_acc:
            best_acc, best_epoch = acc, epoch
    print(f"  лучшая точность: {best_acc:.3f} (эпоха {best_epoch + 1})")
    return net, best_acc


def main():
    ap = argparse.ArgumentParser(description="Имитационное обучение (BC)")
    ap.add_argument("--episodes", type=int, default=40)
    ap.add_argument("--epochs", type=int, default=8)
    ap.add_argument("--noise", type=float, default=0.08)
    ap.add_argument("--heroes", type=int, default=3)
    ap.add_argument("--ticks", type=int, default=None,
                    help="длительность эпизода (по умолчанию из правил)")
    ap.add_argument("--out", default="models/policy_bc.json")
    ap.add_argument("--quick", action="store_true",
                    help="быстрый прогон: мало данных, короткие эпизоды")
    args = ap.parse_args()
    if args.quick:
        args.episodes = min(args.episodes, 8)
        args.ticks = min(args.ticks or 400, 400)
        args.epochs = min(args.epochs, 4)

    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    print(f"[BC] Сбор примеров: {args.episodes} эпизодов...")
    X, Y = collect_episodes(args.episodes, noise=args.noise,
                            heroes_per_team=args.heroes,
                            episode_ticks=args.ticks)
    print(f"[BC] Примеров: {len(X)}; распределение действий: "
          f"{np.bincount(Y, minlength=N_ACTIONS).tolist()}")
    print("[BC] Обучение...")
    net, acc = train(X, Y, epochs=args.epochs)
    net.save(args.out)
    print(f"[BC] Модель сохранена: {args.out} (val_acc={acc:.3f})")


if __name__ == "__main__":
    main()
