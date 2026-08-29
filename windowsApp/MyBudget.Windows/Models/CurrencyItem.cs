namespace MyBudget.Windows.Models;

public sealed class CurrencyItem
{
    public string Code { get; init; } = "";
    public string Name { get; init; } = "";
    public string? Symbol { get; init; }
    public int Decimals { get; init; } = 2;

    public string Etichetta => $"{Code} — {Name}";
}
