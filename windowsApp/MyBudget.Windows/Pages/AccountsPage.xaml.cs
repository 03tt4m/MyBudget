using Microsoft.UI.Xaml.Controls;
using MyBudget.Windows.Dialogs;
using MyBudget.Windows.Models;

namespace MyBudget.Windows.Pages;

public sealed partial class AccountsPage : Page
{
    public AccountsPage()
    {
        InitializeComponent();
        Ricarica();
    }

    private void Ricarica() => ContiList.ItemsSource = AccountsRepository.LoadAll();

    private async void AggiungiButton_Click(object sender, Microsoft.UI.Xaml.RoutedEventArgs e)
    {
        var dialogo = new AddAccountDialog { XamlRoot = XamlRoot };
        var esito = await dialogo.ShowAsync();
        if (esito == ContentDialogResult.Primary)
        {
            Ricarica();
        }
    }
}
