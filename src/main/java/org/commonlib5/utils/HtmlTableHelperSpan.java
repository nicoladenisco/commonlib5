/*
 * Copyright (C) 2025 Nicola De Nisco
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA  02111-1307, USA.
 */
package org.commonlib5.utils;

import java.util.Collection;

/**
 * Classe di utilità per formattare dati in una tabella html.
 * Come la classe base HtmlTableHelper ma applica automaticamente
 * un algoritmo di rowspan sui valori per minimizzare il numero
 * di colonne.
 *
 * @author Nicola De Nisco
 */
public class HtmlTableHelperSpan extends HtmlTableHelper
{
  /**
   * Formata righe della tabella.
   * Viene formattato tutto il tag 'tbody'.
   * @param sb accumulatore dell'HTML
   */
  @Override
  public void formatHtmlRows(StringBuilder sb)
  {
    formatHtmlRowsSpan(sb, null);
  }

  /**
   * Formatta contenuto della tabella.
   * Viene formatta sia l'header che le rige.
   * @param sb accumulatore dell'HTML
   * @param indiceRowSpan le colonne su cui applicare l'algoritmo rowspan (vuoto = tutte)
   */
  public void formatHtmlContent(StringBuilder sb, int... indiceRowSpan)
  {
    formatHtmlHeader(sb);
    formatHtmlRowsSpan(sb, indiceRowSpan);
  }

  /**
   * Formattazione completa della tabella.
   * Usa tableHeader e tableFooter per i tag 'table'.
   * @param sb accumulatore dell'HTML
   * @param indiceRowSpan le colonne su cui applicare l'algoritmo rowspan (vuoto = tutte)
   */
  public void formatHtmlTable(StringBuilder sb, int... indiceRowSpan)
  {
    sb.append(tableHeader).append("\n");
    formatHtmlContent(sb, indiceRowSpan);
    sb.append(tableFooter).append("\n");
  }

  /**
   * Formata righe della tabella.
   * Viene formattato tutto il tag 'tbody'.
   * @param sb accumulatore dell'HTML
   * @param indiceRowSpan le colonne su cui applicare l'algoritmo rowspan (vuoto = tutte)
   */
  public void formatHtmlRowsSpan(StringBuilder sb, int... indiceRowSpan)
  {
    if(rows.isEmpty())
      return;

    // determina dimensione della matrice
    int x = 0, y = rows.size();
    for(Collection<? extends Object> c : rows)
      x = Math.max(x, c.size());

    // popola la matrice con tutti i valori
    String[][] mstr = new String[y][x];
    int row = 0;
    for(Collection<? extends Object> valuesrow : rows)
    {
      int col = 0;
      for(Object val : valuesrow)
      {
        String s = formatValue(row, col, val, "&nbsp;");
        mstr[row][col] = s;
        col++;
      }
      row++;
    }

    // computa la matrice di ripetizione
    int[][] rowspan = new int[y][x];
    if(indiceRowSpan == null || indiceRowSpan.length == 0)
    {
      // applica algoritmo di rowspan su tutte le colonne
      for(int c = 0; c < x; c++)
        computaRowSpan(rowspan, mstr, 0, c, x, y, 1);
    }
    else
    {
      // applica algoritmo di rowspan solo sulle colonne richieste
      for(int c = 0; c < indiceRowSpan.length; c++)
      {
        int col = indiceRowSpan[c];
        if(col >= x)
          throw new IllegalArgumentException("Valore di colonna rowspan eccede la dimensione");
        computaRowSpan(rowspan, mstr, 0, col, x, y, 1);
      }
    }

    formatHtmlRows(sb, mstr, rowspan, x, y);
  }

  protected void computaRowSpan(int[][] rowspan, String[][] mstr, int row, int col, int sx, int sy, int prev)
  {
    if(row >= (sy - 1))
      return;

    if(mstr[row][col].equals(mstr[row + 1][col]))
    {
      rowspan[row][col] += prev;
      computaRowSpan(rowspan, mstr, row + 1, col, sx, sy, prev++);

      if(rowspan[row + 1][col] != 0)
      {
        rowspan[row][col] += rowspan[row + 1][col];
        rowspan[row + 1][col] = -1;
      }
      rowspan[row + 1][col] = -1;
    }

    if(rowspan[row + 1][col] != -1)
      computaRowSpan(rowspan, mstr, row + 1, col, sx, sy, prev);
  }

  protected void formatHtmlRows(StringBuilder sb, String[][] mstr, int[][] rowspan, int sx, int sy)
  {
    if(rows.isEmpty())
      return;

    sb.append("<tbody>\n");
    for(int row = 0; row < sy; row++)
    {
      sb.append("<tr>");
      for(int col = 0; col < sx; col++)
      {
        int rspan = rowspan[row][col];
        String valore = mstr[row][col];

        switch(rspan)
        {
          case 0:
            // nessuno span: emissione senza indicazione
            sb.append("<td>").append(valore).append("</td>");
            break;

          case -1:
            // soppresso da ripetizione
            break;

          default:
            // altri valori: applica rowspan
            sb.append("<td rowspan='").append(rspan + 1).append("'>").append(valore).append("</td>");
            break;
        }
      }
      sb.append("</tr>\n");
    }
    sb.append("</tbody>\n");
  }
}
