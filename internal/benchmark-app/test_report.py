import unittest

import report
import run


def samples():
    for side, mode, trials in run.schedule(0):
        for ui in report.UIS:
            for trial in trials:
                # The cold path is identical for both UIs. Inject a single scheduling
                # stall, a 1 ms profile benefit and a 2 ms change in the candidate.
                delay = 100 if trial == 5 and ui == "views" else 0
                cost = 4 + (mode == "off") + 2 * (side == "candidate")
                yield dict(
                    runner=0, pair=0, side=side, profile=mode, ui=ui, trial=trial,
                    creationNs=(cost + delay) * 1_000_000, creationCpuNs=cost * 1_000_000,
                    frames=[[18_000_000 if trial == 5 else 12_000_000, 16_000_000]] * 120,
                    uiNs=[3_000_000] * 120, initialPssKb=60 * 1024, finalPssKb=64 * 1024,
                    peakRssKb=128 * 1024,
                )


class ReportTest(unittest.TestCase):
    def test_mirror_order(self):
        for order in range(4):
            block = list(run.schedule(order))
            self.assertEqual(len(block), 8)
            self.assertEqual({(s, p) for s, p, _ in block[:4]},
                             {(s, p) for s in report.SIDES for p in report.PROFILES})
            for a, b in zip(block[:4], reversed(block[4:])):
                self.assertEqual(a[:2], b[:2])
                self.assertEqual([*a[2], *b[2]], list(range(report.TRIALS)))

    def test_pooled_metrics_keep_slow_frames(self):
        result = report.summarize(samples())
        self.assertEqual(result["shared", "Creation (ms)"], [(4, 6)])
        self.assertEqual(result["shared", "Profile saving in Creation (ms)"], [(1, 1)])
        self.assertEqual(result["views", "P95 overrun (ms)"], [(2, 2)])
        self.assertEqual(result["views", "PSS growth (MiB)"], [(4, 4)])
        self.assertEqual(result["compose", "Settled PSS (MiB)"], [(64, 64)])

    def test_reject_incomplete_or_duplicate_groups(self):
        data = list(samples())
        for invalid in ([], data[:-1], data + data[:1]):
            with self.assertRaises(ValueError):
                report.summarize(invalid)
