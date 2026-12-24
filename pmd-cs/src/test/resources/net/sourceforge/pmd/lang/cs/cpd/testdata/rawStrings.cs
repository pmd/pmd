class RawStrings
{
    void SingleLine(string name)
    {
        var a = """He said "hi" and ""bye""!""";
        var b = $"""Hello "{name}"!""";
        var c = """"Three quotes: """ inside"""";
        var d = """C:\temp\"""u8;
        var e = """""Four quotes: """" inside""""";
        var f = """x""";
    }

    void MultiLine(string name)
    {
        var json = $$"""
            {
              "name": "{{name}}",
              "path": "C:\"
            }
            """;
        var after = "regular" + "" + @"verbatim ""quoted""";
    }

    void StringsInHoles(bool b, string x, char c)
    {
        var a = $"""a {(b ? $@" x ""{x}""" : "")} b""";
        var d = $$"""a {{(b ? $@" x ""{x}""" : "")}} {b}""";
        var e = $$$"""a {{{(b ? $@" x ""{x}""" : "")}}} {{b}}""";
        var f = $"""a {Trim("""x""")} {Trim($"""y {x}""")} b""";
        var g = $"""a {(c == '"' ? "}" : @"""""")} b""";
        var h = $"""
            a {x /* it's """ */} {
                x // """ and }
            } b
            """;
        var after = "}";
    }
}
