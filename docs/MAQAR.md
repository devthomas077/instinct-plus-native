# المقر نيتف — constraints found while building

Notes that the next design pass has to start from, so it does not re-discover them by guess.

## 1. Meeting room depth collides with the department zones

The scene spec (section 14, deviation 4) recommends raising the meeting room from the web's
1.500 m to 3.000 m so a table and chairs fit. On the current floor that cannot be done without
moving something:

- Floor depth: 8.400 m (z 0.000 to 8.400).
- Meeting room: z 6.300 to 7.800 (1.500 m, as measured).
- Department zone rows: z 3.600 to 5.850 (row 1, slots 0-3) and z 1.125 to 3.375 (row 2).
- A 3.000 m meeting room anchored on the north wall starts at z 4.800, which overlaps the
  department row that reaches z 5.850 by 1.050 m.

Decision for phase one (main, 10 Dec): keep 1.500 m so the first native frame can be compared
against the web build side by side. The layout gets one revision as a single design pass in
phase two, re-cutting the departments to make room.

## 2. A closed room hides its own floor at the spec's camera angle

Camera per spec section 9: elevation 32.0 degrees, yaw -42.0 degrees, 13 m from the floor centre,
target (5.700, 0.600, 4.200). That places the camera outside the north-west corner, 7.490 m up.

With a 2.800 m north wall, the wall's top edge projects onto the floor at z 5.900 (a ray from the
eye grazing the wall top reaches the floor there). Everything north of z 5.900 is hidden, which is
exactly the three rooms at z 6.300 to 7.800: the frame would be a wall, not an office.

Phase one therefore builds the south wall (with the door) and the east wall, and omits the north
and west walls: the two nearest the camera.

## 3. Deviation: the window bands moved to the east wall

The spec puts two 1.600 x 1.200 m window bands on the north wall at a 0.900 m sill. The north wall
is one of the two walls the camera cut away, so in this view those windows would not exist. They
are built on the east wall instead: same size, same sill, at z 1.200-2.800 and z 5.600-7.200 (the
spec's second opening at z 7.600-9.200 does not fit along an 8.400 m wall). The door stays on the
south wall.

Reason (main, 10 Dec): the near walls are cut away for the camera, so openings go on the far walls.
The alternative was raising the camera to 55 degrees, which would buy the windows at the cost of
the whole look.

If all four walls are wanted, the camera has to come up: at 55 degrees elevation the wall edge
projects to z 7.800 and the rooms stay visible. That is a camera decision, not a wall decision.
