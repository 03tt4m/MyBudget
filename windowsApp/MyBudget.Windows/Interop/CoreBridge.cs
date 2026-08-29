using System.Runtime.InteropServices;

namespace MyBudget.Windows.Interop;

/// <summary>
/// Il confine con <c>mybudgetcore.dll</c> - il core Kotlin compilato per
/// Windows nativo (vedi <c>core/src/mingwX64Main/kotlin/it/mybudget/core/bridge/Bridge.kt</c>).
///
/// Ogni funzione esportata di la' e' un C piatto: nessun tipo Kotlin
/// attraversa il confine, solo interi, puntatori e stringhe. Le stringhe che
/// arrivano sono JSON e vanno restituite con <see cref="NativeFreeString"/> -
/// sono allocate sull'heap nativo di Kotlin, non su quello di .NET, e
/// <c>Marshal</c> da solo non saprebbe liberarle.
/// </summary>
internal static partial class CoreBridge
{
    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_init", StringMarshalling = StringMarshalling.Utf8)]
    private static partial int NativeInit(string percorso);

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_free_string")]
    private static partial void NativeFreeString(IntPtr puntatore);

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_accounts_json")]
    private static partial IntPtr NativeAccountsJson();

    /// <summary>Apre il database al percorso indicato. Va chiamata una volta sola, prima di ogni altra funzione qui.</summary>
    public static void Init(string percorsoDatabase)
    {
        var esito = NativeInit(percorsoDatabase);
        if (esito != 0)
        {
            throw new InvalidOperationException(
                $"Impossibile aprire il database del core (codice {esito}): {percorsoDatabase}");
        }
    }

    /// <summary>I conti attivi, come JSON: vedi <see cref="AccountsRepository"/> per la forma tipizzata.</summary>
    public static string AccountsJson()
    {
        var puntatore = NativeAccountsJson();
        try
        {
            return Marshal.PtrToStringUTF8(puntatore) ?? "[]";
        }
        finally
        {
            NativeFreeString(puntatore);
        }
    }
}
