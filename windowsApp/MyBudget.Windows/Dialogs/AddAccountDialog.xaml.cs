using Microsoft.UI.Xaml.Controls;
using MyBudget.Windows.Models;

namespace MyBudget.Windows.Dialogs;

public sealed partial class AddAccountDialog : ContentDialog
{
    public AddAccountDialog()
    {
        InitializeComponent();
        TipoCombo.ItemsSource = AccountsRepository.LoadTypes();
        ValutaCombo.ItemsSource = CurrenciesRepository.LoadAll();
    }

    private void ContentDialog_PrimaryButtonClick(ContentDialog sender, ContentDialogButtonClickEventArgs args)
    {
        ErroreText.Visibility = Microsoft.UI.Xaml.Visibility.Collapsed;
        try
        {
            if (string.IsNullOrWhiteSpace(NomeBox.Text)) throw new InvalidOperationException("Il conto deve avere un nome.");
            var tipo = (AccountTypeItem?)TipoCombo.SelectedItem ?? throw new InvalidOperationException("Scegli un tipo.");
            var valuta = (CurrencyItem?)ValutaCombo.SelectedItem ?? throw new InvalidOperationException("Scegli una valuta.");

            AccountsRepository.Create(NomeBox.Text.Trim(), tipo.Id, valuta.Code);
        }
        catch (Exception ex)
        {
            ErroreText.Text = ex.Message;
            ErroreText.Visibility = Microsoft.UI.Xaml.Visibility.Visible;
            args.Cancel = true;
        }
    }
}
