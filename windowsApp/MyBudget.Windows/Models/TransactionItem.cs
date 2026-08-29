namespace MyBudget.Windows.Models;

/// <summary>Un movimento, cosi' come lo manda <c>mb_transactions_json</c> — gia' unito per transazione.</summary>
public sealed class TransactionItem
{
    public string TxnId { get; init; } = "";

    /// <summary>Giorni dall'epoca, come li tiene il core (kotlinx.datetime.LocalDate.toEpochDays).</summary>
    public long Date { get; init; }

    public string? Note { get; init; }
    public string AccountId { get; init; } = "";
    public string AccountName { get; init; } = "";
    public string? CategoryId { get; init; }
    public string? CategoryName { get; init; }
    public long Amount { get; init; }
    public string Currency { get; init; } = "";

    /// <summary>expense | income | transfer | adjustment</summary>
    public string Kind { get; init; } = "";

    public DateOnly DataVisualizzata => EpochDay.A(Date);

    public string Descrizione => Kind switch
    {
        "transfer" => "Giroconto",
        _ => CategoryName ?? "Senza categoria",
    };

    public string ImportoFormattato
    {
        get
        {
            var decimali = Currency == "JPY" ? 0 : 2;
            var maggiore = Amount / Math.Pow(10, decimali);
            var segno = maggiore > 0 ? "+" : "";
            return $"{segno}{maggiore.ToString("N" + decimali)} {Currency}";
        }
    }
}
