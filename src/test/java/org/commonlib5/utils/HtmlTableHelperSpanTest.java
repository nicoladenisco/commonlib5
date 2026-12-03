/*
 * Copyright (C) 2026 Nicola De Nisco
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

import org.junit.After;
import org.junit.AfterClass;
import static org.junit.Assert.*;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 *
 * @author Nicola De Nisco
 */
public class HtmlTableHelperSpanTest
{

  public HtmlTableHelperSpanTest()
  {
  }

  @BeforeClass
  public static void setUpClass()
  {
  }

  @AfterClass
  public static void tearDownClass()
  {
  }

  @Before
  public void setUp()
  {
  }

  @After
  public void tearDown()
  {
  }

  @Test
  public void testComputaRowSpan()
  {
    System.out.println("computaRowSpan");

    int x = 4;
    int y = 4;
    String[][] mstr =
    {
      {
        "a", "b", "c", "d"
      },
      {
        "a", "x", "y", "z"
      },
      {
        "a", "x", "q", "z"
      },
      {
        "q", "o", "r", "z"
      },
    };

    HtmlTableHelperSpan instance = new HtmlTableHelperSpan();

    int[][] rowspan = new int[y][x];
    for(int c = 0; c < x; c++)
      instance.computaRowSpan(rowspan, mstr, 0, c, x, y, 1);

    //System.out.println("->" + rowspan);
    formtMatrice(rowspan);

    // il risultato corretto è
    //    2    0    0    0
    //   -1    1    0    2
    //   -1   -1    0   -1
    //    0    0    0   -1
  }

  private void formtMatrice(int[][] rowspan)
  {
    for(int[] riga : rowspan)
    {
      for(int valore : riga)
      {
        System.out.printf("%5d", valore);
      }
      System.out.println();
    }
  }

  @Test
  public void testFormatHtmlRows()
  {
    System.out.println("formatHtmlRows");
    StringBuilder sb = null;
    HtmlTableHelperSpan instance = new HtmlTableHelperSpan();
    instance.formatHtmlRows(sb);
    fail("The test case is a prototype.");
  }

}
