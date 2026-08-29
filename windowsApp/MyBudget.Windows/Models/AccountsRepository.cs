using System.Text.Json;
using MyBudget.Windows.Interop;

namespace MyBudget.Windows.Models;

public static class AccountsRepository
{
    private static readonly JsonSerializerOptions Opzioni = new(JsonSerializerDefaults.Web);

    public static List<AccountItem> LoadAll() =>
        JsonSerializer.Deserialize<List<AccountItem>>(CoreBridge.AccountsJson(), Opzioni) ?? [];
}
