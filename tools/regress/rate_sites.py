# gdb script: do the places the framerate patches gate run as often per second
# of game time at 60 and 120 fps as at 30?
#
# Run by hand (tools/regress/rate_sites.sh). RATE_SITES lists source lines
# inside the gated code, "file:line,file:line"; RATE_VALUES lists
# "file:line=expression" to print once when the line is reached. Each stage
# (a TMarDirector) is counted on its own: hits of every line during director
# frames 200 to 800, in 30 fps frames (so 400 to 1600 at 60 fps), which is the
# same stretch of game time at every rate. A site that still ran once per
# drawn frame shows twice or four times the count.
import os

import gdb

DIV = int(os.environ.get('SMS_FRAME_RATE', '30')) // 30
FIRST, LAST = 200 * DIV, 800 * DIV
state = {'stage': 0, 'frames': 0, 'counts': {}}


def report(msg):
    print('rate: ' + msg, flush=True)


class Site(gdb.Breakpoint):
    def stop(self):
        if FIRST <= state['frames'] < LAST:
            state['counts'][self.location] = state['counts'].get(self.location, 0) + 1
        return False


class Value(gdb.Breakpoint):
    def __init__(self, spec):
        where, self.expr = spec.split('=', 1)
        super().__init__(where)
        self.seen = 0

    def stop(self):
        if self.seen < 3:
            self.seen += 1
            try:
                report('stage %d %s %s = %s' % (state['stage'], self.location, self.expr, gdb.parse_and_eval(self.expr)))
            except gdb.error as e:
                report('stage %d %s %s: %s' % (state['stage'], self.location, self.expr, e))
        return False


class Stage(gdb.Breakpoint):
    def stop(self):
        state['stage'] += 1
        state['frames'] = 0
        state['counts'] = {}
        return False


class Direct(gdb.Breakpoint):
    def stop(self):
        state['frames'] += 1
        if state['frames'] == LAST:
            for where in sorted(SITES):
                report('stage %d %s hits %d' % (state['stage'], where, state['counts'].get(where, 0)))
            if state['stage'] >= int(os.environ.get('RATE_STAGES', '2')):
                gdb.execute('kill')
                return True
        return False


SITES = [s for s in os.environ.get('RATE_SITES', '').split(',') if s]
for s in SITES:
    Site(s)
for s in os.environ.get('RATE_VALUES', '').split(','):
    if s:
        Value(s)
Stage('TMarDirector::setup')
Direct('TMarDirector::direct')
