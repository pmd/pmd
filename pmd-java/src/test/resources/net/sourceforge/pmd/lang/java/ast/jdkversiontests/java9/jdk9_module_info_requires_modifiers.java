/*
 * See §7.7.1 Dependences in JLS
 */
module com.example.foo {
    requires static com.example.foo.a;
    requires static transitive com.example.foo.b;
    requires transitive static com.example.foo.c;

    // "transitive" is the name of a module if a separator follows it
    requires transitive;
    requires transitive.d;
    requires static transitive;
    requires transitive transitive;
}
