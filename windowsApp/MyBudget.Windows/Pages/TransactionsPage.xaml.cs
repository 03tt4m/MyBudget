using Microsoft.UI.Xaml.Controls;
using MyBudget.Windows.Dialogs;
using MyBudget.Windows.Models;

namespace MyBudget.Windows.Pages;

public sealed partial class TransactionsPage : Page
{
    public TransactionsPage()
    {
        InitializeComponent();
        Ricarica();
    }

    private void Ricarica()
    {
        var oggi = DateOnly.FromDateTime(DateTime.Now);
        var inizioMese = new DateOnly(oggi.Year, oggi.Month, 1);
        var fineMese = inizioMese.AddMonths(1).AddDays(-1);
        MovimentiList.ItemsSource = TransactionsRepository.Load(inizioMese, fineMese)
            .OrderByDescending(t => t.Date)
            .ToList();
    }

    private async void AggiungiButton_Click(object sender, Microsoft.UI.Xaml.RoutedEventArgs e)
    {
        var dialogo = new AddTransactionDialog { XamlRoot = XamlRoot };
        var esito = await dialogo.ShowAsync();
        if (esito == ContentDialogResult.Primary)
        {
            Ricarica();
        }
    }

    private async void EliminaButton_Click(object sender, Microsoft.UI.Xaml.RoutedEventArgs e)
    {
        var id = (string)((Microsoft.UI.Xaml.FrameworkElement)sender).Tag;
        var conferma = new ContentDialog
        {
            XamlRoot = XamlRoot,
            Title = "Eliminare il movimento?",
            Content = "Non si può annullare da qui.",
            PrimaryButtonText = "Elimina",
            CloseButtonText = "Annulla",
        };
        if (await conferma.ShowAsync() == ContentDialogResult.Primary)
        {
            TransactionsRepository.Delete(id);
            Ricarica();
        }
    }
}
