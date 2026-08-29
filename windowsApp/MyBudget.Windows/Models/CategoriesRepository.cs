using System.Text.Json;
using MyBudget.Windows.Interop;

namespace MyBudget.Windows.Models;

public static class CategoriesRepository
{
    private static readonly JsonSerializerOptions Opzioni = new(JsonSerializerDefaults.Web);

    /// <param name="kind">"expense" oppure "income".</param>
    public static List<CategoryItem> Load(string kind) =>
        JsonSerializer.Deserialize<List<CategoryItem>>(CoreBridge.CategoriesJson(kind), Opzioni) ?? [];
}
