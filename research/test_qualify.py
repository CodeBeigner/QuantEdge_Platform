"""Small numerical regressions for the rules used in the published qualification."""
import numpy as np
import pytest
from hmmlearn.hmm import GaussianHMM
from research.archives import STEP
from research.qualify import FEE, SLIP, filter_step, metrics, simulate, stress


def test_forward_state_uses_only_observations_up_to_decision():
    model = GaussianHMM(2, covariance_type="diag", init_params="")
    model.startprob_ = np.array([.5, .5])
    model.transmat_ = np.array([[.92, .08], [.12, .88]])
    model.means_ = np.array([[-1.], [1.]])
    model.covars_ = np.array([[.5], [.5]])
    sample = np.array([-.8, .3, -.2, 1.4, -.4]).reshape(-1, 1)
    state = model.predict_proba(sample[:1])[-1]
    for i in range(1, len(sample)):
        state = filter_step(model, state, sample[i, 0])
        np.testing.assert_allclose(state, model.predict_proba(sample[:i+1])[-1])


def test_funding_only_charged_to_carried_inventory_and_both_fills_cost_money():
    prices = {t: (100, 100) for t in (0, STEP, 2*STEP)}
    data = {"klines": prices, "markPriceKlines": prices,
            "fundingRate": {0: .10, STEP: .01, 2*STEP: -.005}}
    curve, costs = simulate(data, {0: True}, start=0, end=2*STEP)
    quantity = 1 / (100 * (1 + SLIP) * (1 + FEE))
    assert costs["funding"] == pytest.approx(quantity * 100 * .005)
    assert costs["fills"] == 2
    assert curve[-1] == pytest.approx(1 - costs["funding"] - costs["fees"] - costs["slippage"])


def test_drawdown_uses_previous_peak_and_stress_is_repeatable():
    assert metrics(np.array([1., .8, 1.2, 1.1]), 3)["max_drawdown"] == pytest.approx(.20)
    flat = np.ones(3 * 400 + 1)
    assert stress(flat)["worst_drawdown"] == 0
    assert stress(flat) == stress(flat)
