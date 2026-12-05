"""Обучение с подкреплением: DQN с replay-буфером и целевой сетью.

ИИ-герой играет против эксперт-ботов (с шумом), получает награду из
симуляции и улучшает политику. Обучение полностью локальное (NumPy).
"""
import argparse
import os
import random

import numpy as np

from .features import N_ACTIONS, OBS_DIM, encode
from .nn import MLP
from .rules import RULES
from .sim import Game


class ReplayBuffer:
    def __init__(self, capacity=60000):
        self.capacity = capacity
        self.obs = np.zeros((capacity, OBS_DIM), dtype=np.float32)
        self.act = np.zeros(capacity, dtype=np.int64)
        self.rew = np.zeros(capacity, dtype=np.float32)
        self.next_obs = np.zeros((capacity, OBS_DIM), dtype=np.float32)
        self.done = np.zeros(capacity, dtype=np.float32)
        self.pos = 0
        self.size = 0

    def push(self, obs, act, rew, next_obs, done):
        i = self.pos
        self.obs[i] = obs
        self.act[i] = act
        self.rew[i] = rew
        self.next_obs[i] = next_obs
        self.done[i] = float(done)
        self.pos = (self.pos + 1) % self.capacity
        self.size = min(self.size + 1, self.capacity)

    def sample(self, batch, rng):
        idx = rng.integers(0, self.size, size=batch)
        return (self.obs[idx], self.act[idx], self.rew[idx],
                self.next_obs[idx], self.done[idx])


def q_targets(batch, online, target, gamma):
    obs, act, rew, next_obs, done = batch
    q_next = target.predict(next_obs)
    max_next = q_next.max(axis=1)
    y = online.predict(obs)
    target_q = rew + gamma * max_next * (1.0 - done)
    y[np.arange(len(act)), act] = target_q
    return y


def train_dqn(episodes=120, gamma=0.99, lr=3e-4, batch=64, eps_start=1.0,
              eps_end=0.08, eps_decay_episodes=80, sync_every=400,
              buf_capacity=60000, noise=0.05, seed=0, episode_ticks=None,
              start_steps=1000, log_every=10):
    rng = np.random.default_rng(seed)
    pyrng = random.Random(seed)
    online = MLP([OBS_DIM, 128, 128, N_ACTIONS], seed=seed, lr=lr)
    target = MLP([OBS_DIM, 128, 128, N_ACTIONS], seed=seed, lr=lr)
    target.W = [w.copy() for w in online.W]
    target.b = [b.copy() for b in online.b]
    buf = ReplayBuffer(buf_capacity)

    from .bot import expert_action

    history = []
    total_steps = 0
    for ep in range(episodes):
        g = Game(seed=10000 + ep, heroes_per_team=3, episode_ticks=episode_ticks)
        hero = g.ai_hero
        eps = max(eps_end, eps_start - (eps_start - eps_end)
                  * min(ep, eps_decay_episodes) / max(1, eps_decay_episodes))
        ep_reward, losses = 0.0, []
        obs = encode(g, hero)
        while not g.done:
            if total_steps < start_steps or pyrng.random() < eps:
                action = pyrng.randrange(N_ACTIONS)
            else:
                action = int(np.argmax(online.predict(obs)))
            g.step(action)
            reward = g.pop_reward()
            next_obs = encode(g, hero)
            buf.push(obs, action, reward, next_obs, g.done)
            obs = next_obs
            ep_reward += reward
            total_steps += 1

            if buf.size >= start_steps:
                smp = buf.sample(batch, rng)
                y = q_targets(smp, online, target, gamma)
                losses.append(online.train_batch(smp[0], y, kind="mse"))
            if losses and total_steps % sync_every == 0:
                target.W = [w.copy() for w in online.W]
                target.b = [b.copy() for b in online.b]

        history.append(ep_reward)
        if (ep + 1) % log_every == 0 or ep == 0:
            mean_r = np.mean(history[-log_every:])
            mean_l = np.mean(losses) if losses else float("nan")
            print(f"  эпизод {ep + 1}/{episodes}: reward={ep_reward:7.2f} "
                  f"среднее={mean_r:7.2f} eps={eps:.2f} loss={mean_l:.4f} "
                  f"lvl={hero.level} k={hero.kills} d={hero.deaths} "
                  f"gold={int(hero.gold)}")
    return online, history


def evaluate(net, episodes=5, seed=50000, opponent_noise=0.0):
    """Средняя награда и статистика против эксперт-бота."""
    from .bot import expert_action
    rewards, wins = [], 0
    for ep in range(episodes):
        g = Game(seed=seed + ep, heroes_per_team=3)
        hero = g.ai_hero
        ep_r = 0.0
        while not g.done:
            obs = encode(g, hero)
            action = int(np.argmax(net.predict(obs)))
            g.step(action)
            ep_r += g.pop_reward()
        rewards.append(ep_r)
        if g.winner == hero.team:
            wins += 1
    return float(np.mean(rewards)), wins / max(1, episodes)


def main():
    ap = argparse.ArgumentParser(description="DQN-обучение MOBA ИИ")
    ap.add_argument("--episodes", type=int, default=120)
    ap.add_argument("--lr", type=float, default=3e-4)
    ap.add_argument("--batch", type=int, default=64)
    ap.add_argument("--ticks", type=int, default=None)
    ap.add_argument("--out", default="models/policy_dqn.json")
    ap.add_argument("--eval-episodes", type=int, default=5)
    ap.add_argument("--quick", action="store_true")
    args = ap.parse_args()
    if args.quick:
        args.episodes = min(args.episodes, 25)
        args.ticks = min(args.ticks or 400, 400)
        args.eval_episodes = 2

    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    print(f"[DQN] Обучение: {args.episodes} эпизодов...")
    net, history = train_dqn(episodes=args.episodes, lr=args.lr,
                             batch=args.batch, episode_ticks=args.ticks)
    net.save(args.out)
    print(f"[DQN] Модель сохранена: {args.out}")
    print("[DQN] Оценка против эксперт-бота...")
    mean_r, win_rate = evaluate(net, episodes=args.eval_episodes)
    print(f"[DQN] Средняя награда: {mean_r:.2f}; доля побед: {win_rate:.0%}")


if __name__ == "__main__":
    main()
