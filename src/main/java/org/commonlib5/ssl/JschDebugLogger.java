package org.commonlib5.ssl;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Logger;

/**
 * Logger di diagnostica per JSch, attivabile con la system property
 * {@code -Dcaleido.ssh.debug=true}.
 *
 * <p>
 * Utile per capire il motivo reale di un fallimento di autenticazione (es.
 * formato chiave non supportato, algoritmo di firma rifiutato dal server,
 * chiave con passphrase non attesa), specialmente quando il comportamento
 * differisce tra sistemi operativi pur usando la stessa chiave privata.
 * </p>
 */
final public class JschDebugLogger
{
  private static volatile boolean installed = false;
  private static volatile boolean force = false;

  private JschDebugLogger()
  {
  }

  public static void setForceDebug(boolean b)
  {
    force = b;
  }

  public static void installIfRequested()
  {
    if(installed || !(Boolean.getBoolean("caleido.ssh.debug") || force))
      return;

    synchronized(JschDebugLogger.class)
    {
      if(installed)
        return;

      JSch.setLogger(new Logger()
      {
        @Override
        public boolean isEnabled(int level)
        {
          return true;
        }

        @Override
        public void log(int level, String message)
        {
          System.err.println("[JSch] " + message);
        }
      });

      installed = true;
    }
  }
}
