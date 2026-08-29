using System.Text.Json;
using MyBudget.Windows.Interop;

namespace MyBudget.Windows.Models;

public static class CurrenciesRepository
{
    private static readonly JsonSerializerOptions Opzioni = new(JsonSerializerDefaults.Web);

    public static List<CurrencyItem> LoadAll() =>
        JsonSerializer.Deserialize<List<CurrencyItem>>(CoreBridge.CurrenciesJson(), Opzioni) ?? [];

    public static string BaseCurrency() => CoreBridge.BaseCurrency();
}
