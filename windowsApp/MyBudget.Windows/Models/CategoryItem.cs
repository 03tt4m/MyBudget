namespace MyBudget.Windows.Models;

public sealed class CategoryItem
{
    public string Id { get; init; } = "";
    public string Name { get; init; } = "";
    public string? ParentId { get; init; }
    public string? Icon { get; init; }
    public string? Color { get; init; }
}
