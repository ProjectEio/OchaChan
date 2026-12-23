// Run only against the locally compiled Hex-Rays methods, without a gameplay fallback.
#include "kernels.h"
#include <cassert>
#include <cstdio>

int main() {
    Grid grid{};
    grid.x = -5.5f;
    grid.y = 3.5f;
    grid.width = 1.f;
    grid.height[0] = 1.5f;
    grid.height[1] = 1.f;
    grid.cols = 9;
    grid.rows = 5;
    assert(pf_column(&grid, -9.f) == 0);
    assert(pf_column(&grid, -2.25f) == 3);
    assert(pf_column(&grid, 5.f) == 8);
    assert(pf_row(&grid, 9.f) == 0);
    assert(pf_row(&grid, 1.f) == 1);
    grid.narrow = 1;
    assert(pf_row(&grid, 1.f) == 2);
    assert(pf_row(&grid, -3.f) == 4);
    Body zombie{};
    zombie.hp = 120;
    zombie.armor = 75;
    zombie.shield = 5;
    zombie.maxHP = 270;
    zombie.maxArmor = 370;
    zombie.maxShield = 100;
    assert(pf_health(&zombie) == 200);
    assert(pf_capacity(&zombie) == 740);
    assert(pf_alive(&zombie));
    zombie.hp = 0;
    assert(!pf_alive(&zombie));
    zombie.hp = 10;
    zombie.dead = 1;
    assert(!pf_alive(&zombie));
    Brain brain{};
    brain.hp = 300;
    pf_bite(&brain, 50);
    assert(brain.hp == 250);
    std::puts("PASS ARM64 GridManager, Zombie and Brain (6 IDA functions)");
}
