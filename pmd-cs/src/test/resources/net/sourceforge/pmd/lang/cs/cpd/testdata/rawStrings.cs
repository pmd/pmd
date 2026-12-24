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

    void BracesThatAreText(bool b, int x)
    {
        var a = $"""{(b ? $"{x} {{" : "")} a""";
        var c = $"""{F($"}}")}""";
        var d = $$$"""<li>{{ """;
        var e = $$$""" }}</li>""";
    }

    void QuotesInHoles(int x)
    {
        var a = $"""{x /* }""" */} a""";
        var b = $"""
            {x // }"""
            } b
            """;
        var c = $"""{F("""c "d""")} c""";
        var d = $"""{F($"""{'"'} c""")} d""";
        var e = $"""{F($"{F("}")}", """d""")} e""";
        var f = $"""{F($@"{{ ""{F("}")}""", x)} f""";
        var g = $"""{F(@"c \", """d""")} g""";
        var h = $"""{F(new { A = """c""" })} h""";
        var i = $""""{F(""""c"""")} i"""";
        var j = $$""""{{F(""""c"""")}} j"""";
        var k = $$$""""{{{F(""""c"""")}}} k"""";
        var l = $$$$"""{{{{F("""c""")}}}} l""";
    }
}
