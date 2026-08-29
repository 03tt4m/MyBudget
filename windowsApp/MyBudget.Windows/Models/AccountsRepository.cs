using System.Text.Json;
using MyBudget.Windows.Interop;

namespace MyBudget.Windows.Models;

public static class AccountsRepository
{
    private static readonly JsonSerializerOptions Opzioni = new(JsonSerializerDefaults.Web);

    public static List<AccountItem> LoadAll() =>
        JsonSerializer.Deserialize<List<AccountItem>>(CoreBridge.AccountsJson(), Opzioni) ?? [];

    public static List<AccountTypeItem> LoadTypes() =>
        JsonSerializer.Deserialize<List<AccountTypeItem>>(CoreBridge.AccountTypesJson(), Opzioni) ?? [];

    /// <returns>L'id del conto creato.</returns>
    /// <exception cref="InvalidOperationException">Il core ha rifiutato il modulo (vedi il messaggio).</exception>
    public static string Create(string name, string typeId, string currency)
    {
        var json = JsonSerializer.Serialize(new { name, typeId, currency }, Opzioni);
        return CoreBridge.SaveAccount(json);
    }
}
