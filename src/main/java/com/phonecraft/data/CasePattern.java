package com.phonecraft.data;

/** What is on the back of a phone case, in its second color. Places are counted from the top left of the back. */
public enum CasePattern {
    PLAIN {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return false;
        }
    },
    STRIPES {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return y % 4 < 2;
        }
    },
    DIAGONAL {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return (x + y) % 5 < 2;
        }
    },
    CHECKERS {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return (x / 2 + y / 2) % 2 == 0;
        }
    },
    DOTS {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return y % 3 == 1 && (x + y / 3 * 2) % 4 == 1;
        }
    },
    DIPPED {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return y >= height * 3 / 5 + (x / 2 % 2);
        }
    },
    FRAME {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            int edge = Math.min(Math.min(x, y), Math.min(width - 1 - x, height - 1 - y));
            return edge == 1;
        }
    },
    CREEPER {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return drawn(x, y, width, height, "xx....xx", "xx....xx", "...xx...", "..xxxx..", "..xxxx..", "..x..x..");
        }
    },
    HEART {
        @Override
        public boolean covers(int x, int y, int width, int height) {
            return drawn(x, y, width, height, ".xx..xx.", "xxxxxxxx", "xxxxxxxx", ".xxxxxx.", "..xxxx..", "...xx...");
        }
    };

    /** Whether the second color goes here. */
    public abstract boolean covers(int x, int y, int width, int height);

    /** A picture in the middle, a little below the camera. */
    private static boolean drawn(int x, int y, int width, int height, String... rows) {
        int column = x - (width - rows[0].length()) / 2;
        int row = y - (height - rows.length + 2) / 2;
        return row >= 0 && row < rows.length && column >= 0 && column < rows[0].length() && rows[row].charAt(column) == 'x';
    }
}
