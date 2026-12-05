import numpy as np

from mobai.bc import collect_episodes, train


def test_bc_pipeline_learns_expert():
    X, Y = collect_episodes(2, noise=0.0, episode_ticks=200, log=False)
    assert len(X) == len(Y) and len(X) > 300
    assert X.shape[1] == 48
    net, acc = train(X, Y, epochs=4, batch=64, seed=0)
    assert acc > 0.25
