import json
import socket
import subprocess
import sys
import time

import numpy as np

import pytest


@pytest.fixture(scope="module")
def server_proc():
    proc = subprocess.Popen(
        [sys.executable, "-m", "mobai.server", "--model", "models/policy_bc.json",
         "--port", "8799"],
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    time.sleep(2.5)
    yield proc
    proc.terminate()
    proc.wait(timeout=5)


def test_server_responds_with_action(server_proc):
    with socket.create_connection(("127.0.0.1", 8799), timeout=5) as s:
        obs = np.random.default_rng(0).normal(size=48).astype(np.float32)
        s.sendall((json.dumps({"obs": obs.tolist()}) + "\n").encode())
        data = s.recv(4096)
        resp = json.loads(data.decode().split("\n")[0])
        assert "action" in resp
        assert 0 <= resp["action"] < 16
        assert "name" in resp


def test_server_reports_bad_input(server_proc):
    with socket.create_connection(("127.0.0.1", 8799), timeout=5) as s:
        s.sendall((json.dumps({"obs": [1, 2, 3]}) + "\n").encode())
        data = s.recv(4096)
        resp = json.loads(data.decode().split("\n")[0])
        assert "error" in resp
