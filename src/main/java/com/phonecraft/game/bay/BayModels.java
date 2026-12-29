package com.phonecraft.game.bay;

import com.phonecraft.game.Shape;

/** The cars and people of Volt Bay. Each is added where it is now, since they all move. */
public final class BayModels {
    private static final int GLASS = 0xFF33415F;
    private static final int TIRE = 0xFF2A2D3A;
    private static final int TRIM = 0xFF4B5266;
    private static final int[] SKINS = {0xFFFFD9BD, 0xFFE8B08C, 0xFFB97A56, 0xFF7E4F38};
    private static final int[] SHIRTS = {0xFFFF8E5B, 0xFF3FB7C4, 0xFFFFD84D, 0xFFB98CFF, 0xFFE98BB4, 0xFF6BCB77, 0xFFF4F6FB, 0xFF5E7FA6};
    private static final int[] PANTS = {0xFF3A4668, 0xFF6A5A7E, 0xFF8A7A66, 0xFF2F5D62};
    private static final int[] HAIR = {0xFF3B2A2A, 0xFF7A4A2E, 0xFFE8B75A, 0xFFB5485A, 0xFF4A5AA8};

    private BayModels() {}

    /** The shape of the light goes to a second one, whose colors are added at night. */
    public static void car(Shape day, Shape night, Car car, double clock, boolean dark) {
        float width = car.type.width / 2;
        float length = car.type.length / 2;
        float height = car.type.height;
        float lean = Math.clamp(car.slip() * 0.012F, -0.08F, 0.08F);
        day.place.translation(car.x, 0, car.z).rotateY(-car.yaw).rotateZ(lean);
        night.place.set(day.place);
        boolean low = car.type == Car.Type.DART || car.type == Car.Type.COMET;
        float belt = low ? 0.72F : car.type == Car.Type.MULE ? 1.15F : 0.88F;
        int color = car.color;
        // The front is towards smaller z.
        day.block(color, Shape.scale(color, 1.05F), -width, 0.3F, -length, width, belt, length, -width + 0.08F, -length + (low ? 0.5F : 0.15F), width - 0.08F, length - 0.1F);
        day.box(TRIM, -width - 0.03F, 0.28F, -length - 0.05F, width + 0.03F, 0.45F, length + 0.05F);
        float cabinFront = car.type == Car.Type.MULE ? -length + 0.5F : low ? -0.45F : -length * 0.38F;
        float cabinBack = car.type == Car.Type.MULE ? length - 0.15F : car.type == Car.Type.ZIP ? length - 0.25F : length * 0.62F;
        float slope = low ? 0.75F : 0.45F;
        day.block(GLASS, color, -width + 0.12F, belt, cabinFront, width - 0.12F, height, cabinBack,
                -width + 0.28F, cabinFront + slope, width - 0.28F, cabinBack - (car.type == Car.Type.MULE ? 0.1F : 0.35F));
        if (car.type == Car.Type.MULE) {
            day.box(color, -width + 0.02F, belt - 0.02F, cabinFront + 1.4F, width - 0.02F, height + 0.05F, length - 0.1F);
            day.box(0xFFF4F6FB, -width - 0.01F, 1.3F, 0.1F, width + 0.01F, 1.7F, length - 0.6F);
        } else if (car.type == Car.Type.COMET) {
            day.box(TRIM, -width + 0.05F, 0.95F, length - 0.45F, width - 0.05F, 1.02F, length - 0.05F);
            day.box(0xFF3FE6F0, -0.12F, belt, -length + 0.5F, 0.12F, belt + 0.03F, cabinFront);
            night.glow(0xFF3FE6F0, -width - 0.05F, 0.3F, -length + 0.6F, width + 0.05F, 0.4F, length - 0.6F);
        } else if (car.type == Car.Type.CAB) {
            day.box(0xFFF4F6FB, -0.45F, height, -0.1F, 0.45F, height + 0.28F, 0.25F);
            night.glow(0xFFFFE6A8, -0.46F, height, -0.11F, 0.46F, height + 0.29F, 0.26F);
            for (int i = 0; i < 6; i++) {
                day.box(0xFF2A2D3A, -width - 0.01F, 0.6F, -1.2F + i * 0.45F, width + 0.01F, 0.78F, -0.98F + i * 0.45F);
            }
        } else if (car.type == Car.Type.PATROL) {
            day.box(0xFF3FB7C4, -width - 0.01F, 0.5F, -length + 0.4F, width + 0.01F, 0.8F, length - 0.3F);
            day.box(TRIM, -0.7F, height, -0.05F, 0.7F, height + 0.06F, 0.3F);
            boolean on = car.driver == Car.Driver.PATROL && car.stalled <= 0;
            boolean left = Math.floor(clock * 5) % 2 == 0;
            day.glow(on && left ? 0xFFFFC040 : 0xFF8A6A3A, -0.65F, height + 0.06F, 0, -0.05F, height + 0.24F, 0.25F);
            day.glow(on && !left ? 0xFFFF6FD0 : 0xFF7A3F6A, 0.05F, height + 0.06F, 0, 0.65F, height + 0.24F, 0.25F);
            if (on) {
                night.glow(left ? 0xFFFFC040 : 0xFFFF6FD0, left ? -0.8F : 0, height, -0.1F, left ? 0 : 0.8F, height + 0.35F, 0.35F);
            }
        }
        boolean driven = car.driver != Car.Driver.NOBODY && car.stalled <= 0;
        for (int side = -1; side <= 1; side += 2) {
            float x = side * (width - 0.32F);
            day.glow(driven ? 0xFFFFF6DC : 0xFFD8D3D8, x - 0.2F, 0.5F, -length - 0.07F, x + 0.2F, 0.66F, -length + 0.1F);
            day.glow(car.braking && driven ? 0xFFFF4050 : 0xFFA83244, x - 0.2F, 0.55F, length - 0.1F, x + 0.2F, 0.7F, length + 0.07F);
            if (driven && dark) {
                night.glow(0xFFFFE6A8, x - 0.22F, 0.48F, -length - 0.1F, x + 0.22F, 0.68F, -length + 0.1F);
                night.glow(0xFFFF4050, x - 0.22F, 0.53F, length - 0.1F, x + 0.22F, 0.72F, length + 0.1F);
                beam(night, x, -length);
            }
            for (int end = -1; end <= 1; end += 2) {
                wheel(day, side * (width - 0.1F), end * (length * 0.62F), low ? 0.36F : 0.34F, car.rolled, end < 0 ? car.steer * 0.5F : 0);
            }
        }
        day.place.identity();
        night.place.identity();
    }

    /** The light in front of a car on the street. */
    private static void beam(Shape night, float x, float front) {
        float[][] corners = {{x - 0.2F, front - 0.3F, 0x50}, {x + 0.2F, front - 0.3F, 0x50}, {x + 1.7F, front - 11, 0}, {x - 1.7F, front - 11, 0}};
        org.joml.Vector3f at = new org.joml.Vector3f();
        for (float[] corner : corners) {
            night.place.transformPosition(corner[0], 0.28F, corner[1], at);
            night.corner(at.x, at.y, at.z, 0, 0, (int) corner[2] << 24 | 0xFFE6A8);
        }
    }

    private static void wheel(Shape shape, float x, float z, float radius, float rolled, float turn) {
        var before = new org.joml.Matrix4f(shape.place);
        shape.place.translate(x, radius, z).rotateY(-turn).rotateX(-rolled / radius);
        int sides = 8;
        for (int i = 0; i < sides; i++) {
            double from = Math.PI * 2 * i / sides;
            double to = Math.PI * 2 * (i + 1) / sides;
            float y0 = (float) Math.sin(from) * radius;
            float z0 = (float) Math.cos(from) * radius;
            float y1 = (float) Math.sin(to) * radius;
            float z1 = (float) Math.cos(to) * radius;
            shape.face(TIRE, -0.13F, y0, z0, 0.13F, y0, z0, 0.13F, y1, z1, -0.13F, y1, z1);
            for (int side = -1; side <= 1; side += 2) {
                int color = i % 4 == 0 ? 0xFFE8EDF2 : 0xFF8D93A8;
                shape.face(color, side * 0.135F, 0, 0, side * 0.135F, y0 * 0.65F, z0 * 0.65F, side * 0.135F, y1 * 0.65F, z1 * 0.65F, side * 0.135F, 0, 0);
                shape.face(TIRE, side * 0.13F, y0 * 0.65F, z0 * 0.65F, side * 0.13F, y0, z0, side * 0.13F, y1, z1, side * 0.13F, y1 * 0.65F, z1 * 0.65F);
            }
        }
        shape.place.set(before);
    }

    public static void player(Shape shape, float x, float y, float z, float yaw, float walked, int shirt) {
        shape.place.translation(x, y, z).rotateY(-yaw);
        person(shape, SKINS[1], shirt, 0xFF3A4668, 0xFFFF6FA0, walked, y > 0.05F, true);
    }

    public static void walker(Shape shape, Walker walker) {
        shape.place.translation(walker.x, 0.18F + walker.height(), walker.z).rotateY(-walker.yaw);
        int look = walker.look;
        person(shape, SKINS[look % 4], SHIRTS[look / 4 % 8], PANTS[look / 32 % 4], HAIR[look / 128 % 5], walker.walked, walker.jump > 0, look / 640 % 4 == 0);
    }

    /** Round and simple, like a figure from a toy town. */
    private static void person(Shape shape, int skin, int shirt, int pants, int hair, float walked, boolean jumping, boolean cap) {
        float swing = jumping ? 0.9F : (float) Math.sin(walked * 2.6) * 0.55F;
        var middle = new org.joml.Matrix4f(shape.place);
        for (int side = -1; side <= 1; side += 2) {
            shape.place.set(middle).translate(side * 0.12F, 0.78F, 0).rotateX(side * swing);
            shape.column(0xFF2A2D3A, 6, 0, -0.04F, -0.78F, 0.13F, -0.66F, 0.1F);
            shape.column(pants, 6, 0, 0, -0.68F, 0.09F, 0, 0.12F);
            shape.place.set(middle).translate(side * 0.3F, 1.3F, 0).rotateX(jumping ? 2.6F : -side * swing).rotateZ(side * 0.15F);
            shape.column(shirt, 6, 0, 0, -0.32F, 0.08F, 0, 0.09F);
            shape.column(skin, 6, 0, 0, -0.56F, 0.07F, -0.32F, 0.065F);
        }
        shape.place.set(middle);
        shape.column(pants, 8, 0, 0, 0.7F, 0.23F, 0.86F, 0.24F);
        shape.column(shirt, 8, 0, 0, 0.84F, 0.25F, 1.4F, 0.2F);
        shape.column(skin, 6, 0, 0, 1.36F, 0.08F, 1.5F, 0.08F);
        shape.ball(skin, 8, 0, 1.68F, 0, 0.22F);
        shape.column(hair, 8, 0, 0.03F, 1.7F, 0.245F, 1.88F, 0.17F);
        if (cap) {
            shape.box(hair, -0.16F, 1.74F, -0.42F, 0.16F, 1.78F, -0.1F);
        }
        for (int side = -1; side <= 1; side += 2) {
            shape.glow(0xFF232838, side * 0.08F - 0.025F, 1.66F, -0.225F, side * 0.08F + 0.025F, 1.73F, -0.2F);
        }
        shape.place.identity();
    }

    /** A battery that shines and turns. */
    public static void cell(Shape shape, BayCity.Spot spot, double clock) {
        shape.place.translation(spot.x(), 1.1F + (float) Math.sin(clock * 2 + spot.x()) * 0.15F, spot.z()).rotateY((float) clock * 2);
        shape.column(0xFF3FE6F0, 8, 0, 0, -0.45F, 0.28F, 0.4F, 0.28F);
        shape.column(0xFFFFE14D, 8, 0, 0, -0.15F, 0.3F, 0.12F, 0.3F);
        shape.column(0xFFF4F6FB, 8, 0, 0, 0.4F, 0.12F, 0.52F, 0.12F);
        shape.place.identity();
    }

    /** A pillar of light on a place. It fades to its top. */
    public static void pillar(Shape shape, BayCity.Spot spot, int color, float radius, float height, double clock) {
        int low = color & 0xFFFFFF | 0x68000000;
        int high = color & 0xFFFFFF;
        for (int i = 0; i < 16; i++) {
            double from = Math.PI * 2 * i / 16 + clock * 0.5;
            double to = Math.PI * 2 * (i + 1) / 16 + clock * 0.5;
            float x0 = spot.x() + (float) Math.sin(from) * radius;
            float z0 = spot.z() + (float) Math.cos(from) * radius;
            float x1 = spot.x() + (float) Math.sin(to) * radius;
            float z1 = spot.z() + (float) Math.cos(to) * radius;
            shape.corner(x0, 0.1F, z0, 0, 0, low);
            shape.corner(x1, 0.1F, z1, 0, 0, low);
            shape.corner(x1, height, z1, 0, 0, high);
            shape.corner(x0, height, z0, 0, 0, high);
        }
    }

    /** Something dark below a thing that moves. It fades to its edge. */
    public static void shadow(Shape shape, float x, float y, float z, float yaw, float halfWidth, float halfLength) {
        float sin = (float) Math.sin(yaw);
        float cos = (float) Math.cos(yaw);
        for (int i = 0; i < 12; i++) {
            shape.corner(x, y, z, 0, 0, 0x90141A2C);
            for (int end = 0; end < 2; end++) {
                double angle = Math.PI * 2 * (i + end) / 12;
                float right = (float) Math.sin(angle) * halfWidth * 1.3F;
                float forward = (float) Math.cos(angle) * halfLength * 1.2F;
                shape.corner(x + cos * right + sin * forward, y, z + sin * right - cos * forward, 0, 0, 0x00141A2C);
            }
            shape.corner(x, y, z, 0, 0, 0x90141A2C);
        }
    }

    /** A ring on the ground that gets wider. */
    public static void ring(Shape shape, float x, float z, float radius, int color) {
        for (int i = 0; i < 28; i++) {
            double from = Math.PI * 2 * i / 28;
            double to = Math.PI * 2 * (i + 1) / 28;
            float inner = Math.max(0, radius - 3);
            int clear = color & 0xFFFFFF;
            shape.corner(x + (float) Math.sin(from) * inner, 0.6F, z + (float) Math.cos(from) * inner, 0, 0, clear);
            shape.corner(x + (float) Math.sin(to) * inner, 0.6F, z + (float) Math.cos(to) * inner, 0, 0, clear);
            shape.corner(x + (float) Math.sin(to) * radius, 0.6F, z + (float) Math.cos(to) * radius, 0, 0, color);
            shape.corner(x + (float) Math.sin(from) * radius, 0.6F, z + (float) Math.cos(from) * radius, 0, 0, color);
        }
    }

    /** The wheel at the end of the pier. */
    public static void wheel(Shape day, Shape night, double clock) {
        float x = BayCity.PIER_X;
        float z = BayCity.PIER_END + 14;
        float middle = 21;
        float radius = 18;
        for (int side = -1; side <= 1; side += 2) {
            day.block(0xFFF4F6FB, 0xFFF4F6FB, x + side * 8 - 0.5F, -4, z - 1.6F, x + side * 8 + 0.5F, middle, z + 1.6F, x - 0.5F, z - 1.6F, x + 0.5F, z + 1.6F);
        }
        int cabins = 12;
        int[] colors = {0xFFFF8E5B, 0xFF3FB7C4, 0xFFFFD84D, 0xFFE98BB4};
        for (int i = 0; i < cabins; i++) {
            float angle = (float) (Math.PI * 2 * i / cabins + clock * 0.12);
            day.place.translation(x, middle, z).rotateZ(angle);
            day.box(0xFFE8EDF2, -0.12F, 0, -1.1F, 0.12F, radius, -0.9F);
            day.box(0xFFE8EDF2, -radius * 0.26F, radius * 0.96F, -1.1F, radius * 0.26F, radius * 0.985F, -0.8F);
            night.place.set(day.place);
            night.glow(colors[i % 4], -0.2F, radius * 0.2F, -1.15F, 0.2F, radius, -0.85F);
            float cabinX = x - (float) Math.sin(angle) * radius;
            float cabinY = middle + (float) Math.cos(angle) * radius;
            day.place.translation(cabinX, cabinY, z);
            day.block(colors[i % 4], 0xFFF4F6FB, -1.1F, -2.4F, -1, 1.1F, -0.6F, 1, -1.1F, -1, 1.1F, 1);
        }
        day.place.identity();
        night.place.identity();
    }
}
