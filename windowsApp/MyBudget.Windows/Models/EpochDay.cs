namespace MyBudget.Windows.Models;

/// <summary>
/// Giorni dall'epoca (1970-01-01), lo stesso conteggio che usa
/// <c>kotlinx.datetime.LocalDate.toEpochDays()</c> nel core. Le date
/// attraversano il confine cosi' e non come stringa, per non dover
/// concordare un formato.
/// </summary>
public static class EpochDay
{
    private static readonly DateOnly Epoca = new(1970, 1, 1);

    public static long Di(DateOnly data) => data.DayNumber - Epoca.DayNumber;

    public static DateOnly A(long epochDay) => Epoca.AddDays(checked((int)epochDay));
}
