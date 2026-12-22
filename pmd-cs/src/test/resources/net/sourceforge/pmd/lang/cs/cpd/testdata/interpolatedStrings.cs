class InterpolatedStrings
{
    void Formats()
    {
        var a = $@"{duration:hh\\:mm\\:ss\\.fff}";
        var b = $@"{duration:hh\:mm\:ss}";
        var c = $"{duration:hh\\:mm\\:ss}";
        var d = $"{date:HH:mm:ss} and {amount,10:#,##0;(#,##0)}";
    }

    void ColonsInExpressions()
    {
        var a = $"{(x ? 1 : 2)} and {(x ? 1 : y ? 2 : 3):F2}";
        var b = $"{values[x ? 1 : 2]:N0}";
        var c = $"{y switch { 1 => x ? 1 : 2, _ => 3 }:N0}";
        var d = $"{(x ? $"{date:HH:mm}" : "none")} end";
    }
}
