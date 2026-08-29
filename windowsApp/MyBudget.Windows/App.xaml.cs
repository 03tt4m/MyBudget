using Microsoft.UI.Xaml;

namespace MyBudget.Windows;

/// <summary>
/// Il punto di ingresso: apre la finestra principale, e basta. La logica
/// dell'app non sta qui - sta nel core condiviso, dietro <see cref="Interop.CoreBridge"/>.
/// </summary>
public partial class App : Application
{
    private Window? finestra;

    public App()
    {
        InitializeComponent();
    }

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        finestra = new MainWindow();
        finestra.Activate();
    }
}
