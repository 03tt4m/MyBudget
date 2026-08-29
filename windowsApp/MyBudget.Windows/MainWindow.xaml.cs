using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using MyBudget.Windows.Interop;
using MyBudget.Windows.Pages;

namespace MyBudget.Windows;

public sealed partial class MainWindow : Window
{
    public MainWindow()
    {
        InitializeComponent();
        ApriDatabase();
        ContenutoFrame.Navigate(typeof(TransactionsPage));
        VoceMovimenti.IsSelected = true;
    }

    private void ApriDatabase()
    {
        // Stesso file del database che gia' usano il telefono (via
        // sincronizzazione) e l'app Compose per Windows: nessun dato duplicato,
        // nessuna migrazione da fare, il rifacimento legge quello che c'e' gia'.
        var cartella = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "MyBudget");
        Directory.CreateDirectory(cartella);
        CoreBridge.Init(Path.Combine(cartella, "mybudget.db"));
    }

    private void Navigazione_SelectionChanged(NavigationView sender, NavigationViewSelectionChangedEventArgs args)
    {
        var voce = args.SelectedItemContainer as NavigationViewItem;
        switch (voce?.Tag as string)
        {
            case "conti": ContenutoFrame.Navigate(typeof(AccountsPage)); break;
            case "movimenti": ContenutoFrame.Navigate(typeof(TransactionsPage)); break;
        }
    }
}
