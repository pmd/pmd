/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

/**
 * @see <a href="https://openjdk.org/jeps/401">JEP 401: Value Objects (Preview)</a> (Java 28)
 */
public value class Jep401_ValueClasses {
    private int x; // implicitly final
    private static int count;

    Jep401_ValueClasses(int x) {
        this.x = x;
    }

    value record Point(int x, int y) {}

    static abstract value class Shape {
        abstract double area();
    }

    static final value class Circle extends Shape {
        double r;

        Circle(double r) {
            this.r = r;
            super();
        }

        @Override
        double area() {
            return Math.PI * r * r;
        }
    }

    sealed abstract value class Expr permits Literal {}

    final value class Literal extends Expr {}

    @Deprecated value class Annotated {}

    void localValueClasses() {
        value class Local {}
        value record LocalRecord(int a) {}
        abstract value class LocalAbstract {}
        final value class LocalFinal {}
    }

    // "value" is still a valid identifier for variables and methods
    int value = 1;

    int value(int value) {
        int other = value;
        value = other + 1;
        return value;
    }
}
