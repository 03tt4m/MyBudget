namespace MyBudget.Windows.Models;

/// <summary>Un conto, cosi' come lo manda <c>mb_accounts_json</c>.</summary>
public sealed class AccountItem
{
    public string Id { get; init; } = "";
    public string Name { get; init; } = "";
    public string TypeName { get; init; } = "";
    public string Currency { get; init; } = "";

    /// <summary>In centesimi (o l'unita' minima della valuta), come nel core.</summary>
    public long Balance { get; init; }

    /// <summary>
    /// Formattazione minima, in attesa che il core esponga anche i decimali
    /// per valuta (oggi solo lo yen ne ha zero, tutto il resto due) - quando
    /// arrivera' una vista valute sul confine, questa eccezione va tolta da
    /// qui e chiesta a lui.
    /// </summary>
    public string BalanceFormatted
    {
        get
        {
            var decimali = Currency == "JPY" ? 0 : 2;
            var maggiore = Balance / Math.Pow(10, decimali);
            return $"{maggiore.ToString("N" + decimali)} {Currency}";
        }
    }
}
