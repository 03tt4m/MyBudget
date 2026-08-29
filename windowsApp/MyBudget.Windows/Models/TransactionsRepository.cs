using System.Text.Json;
using MyBudget.Windows.Interop;

namespace MyBudget.Windows.Models;

public static class TransactionsRepository
{
    private static readonly JsonSerializerOptions Opzioni = new(JsonSerializerDefaults.Web);

    public static List<TransactionItem> Load(DateOnly da, DateOnly a) =>
        JsonSerializer.Deserialize<List<TransactionItem>>(
            CoreBridge.TransactionsJson(EpochDay.Di(da), EpochDay.Di(a)), Opzioni) ?? [];

    /// <param name="kind">"expense" oppure "income".</param>
    public static string SaveExpenseIncome(string kind, DateOnly data, string accountId, string categoryId, long amountMinor, string? note)
    {
        var json = JsonSerializer.Serialize(new
        {
            kind,
            dateEpochDay = EpochDay.Di(data),
            accountId,
            categoryId,
            amountMinor,
            note,
        }, Opzioni);
        return CoreBridge.SaveExpenseIncome(json);
    }

    public static string SaveTransfer(DateOnly data, string fromAccountId, string toAccountId, long amountMinor, string? note)
    {
        var json = JsonSerializer.Serialize(new
        {
            dateEpochDay = EpochDay.Di(data),
            fromAccountId,
            toAccountId,
            amountMinor,
            note,
        }, Opzioni);
        return CoreBridge.SaveTransfer(json);
    }

    public static void Delete(string id) => CoreBridge.DeleteTransaction(id);
}
