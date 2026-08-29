using Microsoft.UI.Xaml;
using MyBudget.Windows.Interop;
using MyBudget.Windows.Models;

namespace MyBudget.Windows;

public sealed partial class MainWindow : Window
{
    public MainWindow()
    {
        InitializeComponent();
        CaricaConti();
    }

    private void CaricaConti()
    {
        // Stesso file del database che gia' usano il telefono (via
        // sincronizzazione) e l'app Compose per Windows: nessun dato duplicato,
        // nessuna migrazione da fare, il rifacimento legge quello che c'e' gia'.
        var cartella = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "MyBudget");
        Directory.CreateDirectory(cartella);
        var percorso = Path.Combine(cartella, "mybudget.db");
        File.WriteAllText(Path.Combine(Path.GetTempPath(), "mybudget-debug.log"), $"percorso={percorso}\ncartella-esiste={Directory.Exists(cartella)}\n");

        CoreBridge.Init(percorso);
        ContiList.ItemsSource = AccountsRepository.LoadAll();
    }
}
