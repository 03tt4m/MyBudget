using Microsoft.UI.Xaml.Controls;
using MyBudget.Windows.Models;

namespace MyBudget.Windows.Dialogs;

/// <summary>
/// Il modulo per un movimento nuovo: uscita, entrata o giroconto, un conto
/// solo (o due, per il giroconto), niente split e niente valuta diversa da
/// quella del conto - la stessa semplificazione di
/// <c>mb_save_expense_income_json</c>/<c>mb_save_transfer_json</c> nel core.
/// Uno split o un cambio valuta si continuano a fare dall'app Compose,
/// finche' questa schermata non li copre anche lei.
/// </summary>
public sealed partial class AddTransactionDialog : ContentDialog
{
    private readonly List<AccountItem> conti;
    private readonly List<CurrencyItem> valute;

    public AddTransactionDialog()
    {
        InitializeComponent();

        conti = AccountsRepository.LoadAll();
        valute = CurrenciesRepository.LoadAll();

        ContoCombo.ItemsSource = conti;
        ContoOrigineCombo.ItemsSource = conti;
        ContoDestinazioneCombo.ItemsSource = conti;
        DataPicker.Date = DateTimeOffset.Now;

        CaricaCategorie();
    }

    private void TipoRadio_SelectionChanged(object sender, Microsoft.UI.Xaml.Controls.SelectionChangedEventArgs e)
    {
        var giroconto = TipoRadio.SelectedIndex == 2;
        PannelloSpesaEntrata.Visibility = giroconto ? Microsoft.UI.Xaml.Visibility.Collapsed : Microsoft.UI.Xaml.Visibility.Visible;
        PannelloGiroconto.Visibility = giroconto ? Microsoft.UI.Xaml.Visibility.Visible : Microsoft.UI.Xaml.Visibility.Collapsed;
        if (!giroconto) CaricaCategorie();
    }

    private void CaricaCategorie()
    {
        var kind = TipoRadio.SelectedIndex == 1 ? "income" : "expense";
        CategoriaCombo.ItemsSource = CategoriesRepository.Load(kind);
    }

    private void ContentDialog_PrimaryButtonClick(ContentDialog sender, ContentDialogButtonClickEventArgs args)
    {
        ErroreText.Visibility = Microsoft.UI.Xaml.Visibility.Collapsed;
        try
        {
            if (TipoRadio.SelectedIndex == 2) SalvaGiroconto();
            else SalvaSpesaEntrata();
        }
        catch (Exception ex)
        {
            ErroreText.Text = ex.Message;
            ErroreText.Visibility = Microsoft.UI.Xaml.Visibility.Visible;
            args.Cancel = true;
        }
    }

    private void SalvaSpesaEntrata()
    {
        var conto = (AccountItem?)ContoCombo.SelectedItem
            ?? throw new InvalidOperationException("Scegli un conto.");
        var categoria = (CategoryItem?)CategoriaCombo.SelectedItem
            ?? throw new InvalidOperationException("Scegli una categoria.");
        var importo = ImportoMinore(conto.Currency);
        var kind = TipoRadio.SelectedIndex == 1 ? "income" : "expense";

        TransactionsRepository.SaveExpenseIncome(
            kind, DataScelta(), conto.Id, categoria.Id, importo, NotaBox.Text);
    }

    private void SalvaGiroconto()
    {
        var origine = (AccountItem?)ContoOrigineCombo.SelectedItem
            ?? throw new InvalidOperationException("Scegli il conto di partenza.");
        var destinazione = (AccountItem?)ContoDestinazioneCombo.SelectedItem
            ?? throw new InvalidOperationException("Scegli il conto di arrivo.");
        var importo = ImportoMinore(origine.Currency);

        TransactionsRepository.SaveTransfer(DataScelta(), origine.Id, destinazione.Id, importo, NotaBox.Text);
    }

    private DateOnly DataScelta() =>
        DateOnly.FromDateTime((DataPicker.Date ?? DateTimeOffset.Now).DateTime);

    private long ImportoMinore(string valuta)
    {
        var testo = ImportoBox.Text.Replace(',', '.');
        if (!decimal.TryParse(testo, System.Globalization.NumberStyles.Number, System.Globalization.CultureInfo.InvariantCulture, out var importo) || importo <= 0)
        {
            throw new InvalidOperationException("L'importo deve essere un numero maggiore di zero.");
        }
        var decimali = valute.FirstOrDefault(v => v.Code == valuta)?.Decimals ?? 2;
        return (long)Math.Round(importo * (decimal)Math.Pow(10, decimali));
    }
}
