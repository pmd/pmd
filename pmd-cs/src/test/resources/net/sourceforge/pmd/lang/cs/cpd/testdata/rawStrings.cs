class RawStrings
{
    void SingleLine(string name)
    {
        var a = """He said "hi" and ""bye""!""";
        var b = $"""Hello "{name}"!""";
        var c = """"Three quotes: """ inside"""";
        var d = """C:\temp\"""u8;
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
}
