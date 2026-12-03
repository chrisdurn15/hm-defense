"""BSD/Darwin random()/srandom() (TYPE_3 additive feedback generator), reimplemented in Python."""


class DarwinRandom:
    DEG, SEP = 31, 3

    def __init__(self, seed: int):
        self.seed(seed)

    @staticmethod
    def _good_rand(x: int) -> int:
        # Park-Miller "minimal standard" generator, computed with Schrage's method as libc does.
        hi, lo = divmod(x, 127773)
        x = 16807 * lo - 2836 * hi
        if x < 0:
            x += 0x7FFFFFFF
        return x

    def seed(self, seed: int):
        s = [0] * self.DEG
        s[0] = seed & 0xFFFFFFFF
        if s[0] >= 0x80000000:
            s[0] -= 1 << 32
        for i in range(1, self.DEG):
            s[i] = self._good_rand(s[i - 1]) & 0xFFFFFFFF
        self.state = s
        self.f, self.r = self.SEP, 0
        for _ in range(10 * self.DEG):
            self.random()

    def random(self) -> int:
        s = self.state
        s[self.f] = (s[self.f] + s[self.r]) & 0xFFFFFFFF
        result = (s[self.f] >> 1) & 0x7FFFFFFF
        self.f = (self.f + 1) % self.DEG
        self.r = (self.r + 1) % self.DEG
        return result
