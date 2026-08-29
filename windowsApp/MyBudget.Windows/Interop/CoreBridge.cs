using System.Runtime.InteropServices;

namespace MyBudget.Windows.Interop;

/// <summary>
/// Il confine con <c>mybudgetcore.dll</c> - il core Kotlin compilato per
/// Windows nativo (vedi <c>core/src/mingwX64Main/kotlin/it/mybudget/core/bridge/Bridge*.kt</c>).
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

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_currencies_json")]
    private static partial IntPtr NativeCurrenciesJson();

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_base_currency")]
    private static partial IntPtr NativeBaseCurrency();

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_categories_json", StringMarshalling = StringMarshalling.Utf8)]
    private static partial IntPtr NativeCategoriesJson(string kind);

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_transactions_json")]
    private static partial IntPtr NativeTransactionsJson(long daEpochDay, long aEpochDay);

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_save_expense_income_json", StringMarshalling = StringMarshalling.Utf8)]
    private static partial IntPtr NativeSaveExpenseIncomeJson(string json);

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_save_transfer_json", StringMarshalling = StringMarshalling.Utf8)]
    private static partial IntPtr NativeSaveTransferJson(string json);

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_delete_transaction", StringMarshalling = StringMarshalling.Utf8)]
    private static partial void NativeDeleteTransaction(string id);

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_account_types_json")]
    private static partial IntPtr NativeAccountTypesJson();

    [LibraryImport("mybudgetcore.dll", EntryPoint = "mb_save_account_json", StringMarshalling = StringMarshalling.Utf8)]
    private static partial IntPtr NativeSaveAccountJson(string json);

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

    private static string LeggiEliberaStringa(IntPtr puntatore)
    {
        try
        {
            return Marshal.PtrToStringUTF8(puntatore) ?? "";
        }
        finally
        {
            NativeFreeString(puntatore);
        }
    }

    public static string AccountsJson() => LeggiEliberaStringa(NativeAccountsJson());
    public static string CurrenciesJson() => LeggiEliberaStringa(NativeCurrenciesJson());
    public static string BaseCurrency() => LeggiEliberaStringa(NativeBaseCurrency());
    public static string CategoriesJson(string kind) => LeggiEliberaStringa(NativeCategoriesJson(kind));
    public static string TransactionsJson(long daEpochDay, long aEpochDay) => LeggiEliberaStringa(NativeTransactionsJson(daEpochDay, aEpochDay));

    /// <returns>L'id della transazione salvata.</returns>
    /// <exception cref="InvalidOperationException">Il core ha rifiutato il movimento (vedi il messaggio).</exception>
    public static string SaveExpenseIncome(string json) => LeggiORilanciaErrore(NativeSaveExpenseIncomeJson(json));

    public static string SaveTransfer(string json) => LeggiORilanciaErrore(NativeSaveTransferJson(json));

    public static void DeleteTransaction(string id) => NativeDeleteTransaction(id);
    public static string AccountTypesJson() => LeggiEliberaStringa(NativeAccountTypesJson());
    public static string SaveAccount(string json) => LeggiORilanciaErrore(NativeSaveAccountJson(json));

    private static string LeggiORilanciaErrore(IntPtr puntatore)
    {
        var risultato = LeggiEliberaStringa(puntatore);
        if (risultato.StartsWith("errore:", StringComparison.Ordinal))
        {
            throw new InvalidOperationException(risultato["errore:".Length..]);
        }
        return risultato;
    }
}
