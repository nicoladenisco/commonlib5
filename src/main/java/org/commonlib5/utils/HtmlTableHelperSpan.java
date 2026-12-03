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

import java.util.ArrayList;
import java.util.Collection;

/**
 * Classe di utilità per formattare dati in una tabella html.
 *
 * @author Nicola De Nisco
 */
public class HtmlTableHelperSpan extends HtmlTableHelper
{
  protected final ArrayList<Collection<? extends Object>> spanBuffer = new ArrayList<>();

  /**
   * Formata righe della tabella.
   * Viene formattato tutto il tag 'tbody'.
   * @param sb accumulatore dell'HTML
   */
  @Override
  public void formatHtmlRows(StringBuilder sb)
  {
    if(rows.isEmpty())
      return;

    spanBuffer.clear();

    int x = 0, y = rows.size();
    for(Collection<? extends Object> c : rows)
      x = Math.max(x, c.size());

    // popola la matrice con tutti i valori
    String[][] mstr = new String[x][y];
    int row = 0;
    for(Collection<? extends Object> valuesrow : rows)
    {
      int col = 0;
      for(Object val : valuesrow)
      {
        String s = formatValue(row, col, val, "&nbsp;");
        mstr[col][row] = s;
        col++;
      }
      row++;
    }

    int[][] rowspan = new int[x][y];
    for(int c = 0; c < x; c++)
      computaRowSpan(rowspan, mstr, 0, c, x, y, 0);

    super.formatHtmlRows(sb);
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
}
