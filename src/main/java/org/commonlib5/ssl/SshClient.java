package org.commonlib5.ssl;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Client SSH basato su JSch per l'esecuzione di comandi remoti.
 *
 * <p>
 * Il client apre una nuova connessione per ogni comando e non chiude gli
 * stream forniti dal chiamante.
 * </p>
 */
public final class SshClient
{
  public static final int DEFAULT_PORT = 22;
  public static final int BUFFER_SIZE = 16 * 1024;

  private final String host;
  private final int port;
  private final String username;
  private final String password;
  private final Path privateKey;
  private final String privateKeyPassphrase;
  private Path knownHosts;
  private boolean strictHostKeyChecking = true;

  public SshClient(String host, String username, String password)
  {
    this(host, DEFAULT_PORT, username, password, null, null);
  }

  public SshClient(String host, String username, Path privateKey)
  {
    this(host, DEFAULT_PORT, username, null, privateKey, null);
  }

  public SshClient(String host, int port, String username, String password)
  {
    this(host, port, username, password, null, null);
  }

  public SshClient(String host, int port, String username, Path privateKey, String privateKeyPassphrase)
  {
    this(host, port, username, null, privateKey, privateKeyPassphrase);
  }

  private SshClient(String host, int port, String username, String password, Path privateKey,
     String privateKeyPassphrase)
  {
    if(host == null || host.isBlank())
      throw new IllegalArgumentException("Host obbligatorio");
    if(username == null || username.isBlank())
      throw new IllegalArgumentException("Username obbligatorio");
    if(password == null && privateKey == null)
      throw new IllegalArgumentException("Specificare password o chiave privata");
    if(password != null && privateKey != null)
      throw new IllegalArgumentException("Specificare una sola modalità di autenticazione");
    if(port < 1 || port > 65535)
      throw new IllegalArgumentException("Porta non valida: " + port);

    if(privateKey != null && !Files.isReadable(privateKey))
      throw new IllegalArgumentException("Il file chiave privata " + privateKey + " non è leggibile.");

    this.host = host;
    this.port = port;
    this.username = username;
    this.password = password;
    this.privateKey = privateKey;
    this.privateKeyPassphrase = privateKeyPassphrase;
  }

  public SshClient(String hostAndUsername, Path privateKey)
  {
    if(hostAndUsername == null || hostAndUsername.isBlank())
      throw new IllegalArgumentException("hostAndUsername obbligatorio");

    if(privateKey != null && !Files.isReadable(privateKey))
      throw new IllegalArgumentException("Il file chiave privata " + privateKey + " non è leggibile.");

    String[] ss = hostAndUsername.split("\\@");
    if(ss.length < 2)
      throw new IllegalArgumentException("il nome server deve essere nella forma utente@server");

    this.host = ss[1];
    this.port = DEFAULT_PORT;
    this.username = ss[0];
    this.password = null;
    this.privateKey = privateKey;
    this.privateKeyPassphrase = null;
  }

  /** Imposta il file known_hosts usato per verificare la chiave del server. */
  public SshClient knownHosts(Path knownHosts)
  {
    this.knownHosts = knownHosts;
    return this;
  }

  /** Disabilita il controllo della chiave host solo per scenari controllati. */
  public SshClient strictHostKeyChecking(boolean enabled)
  {
    this.strictHostKeyChecking = enabled;
    return this;
  }

  /**
   * Configura se ignorare la verifica della chiave host.
   *
   * <p>
   * Usare {@code true} solo in reti affidabili o ambienti di test: disabilita
   * la protezione contro attacchi man-in-the-middle.
   * </p>
   */
  public SshClient ignoreKnownHosts(boolean ignore)
  {
    this.strictHostKeyChecking = !ignore;
    return this;
  }

  /**
   * Esegue un comando remoto inviando stdout e stderr nello stesso stream.
   *
   * @return codice di uscita del comando remoto
   */
  public int execute(String command, OutputStream output)
     throws IOException
  {
    return execute(command, output, output);
  }

  /**
   * Esegue un comando remoto inviando stdout e stderr su stream distinti.
   * Gli stream non vengono chiusi da questo metodo.
   *
   * @return codice di uscita del comando remoto
   */
  public int execute(String command, OutputStream stdout, OutputStream stderr)
     throws IOException
  {
    if(command == null || command.isBlank())
      throw new IllegalArgumentException("Comando obbligatorio");
    if(stdout == null)
      throw new IllegalArgumentException("Stream stdout obbligatorio");
    if(stderr == null)
      throw new IllegalArgumentException("Stream stderr obbligatorio");

    Session session = null;
    ChannelExec channel = null;
    try
    {
      session = openSession();
      channel = (ChannelExec) session.openChannel("exec");
      channel.setCommand(command);
      channel.setErrStream(stderr);
      InputStream input = new BufferedInputStream(channel.getInputStream());
      channel.connect();
      copy(input, stdout);
      stdout.flush();
      stderr.flush();

      while(!channel.isClosed())
      {
        try
        {
          Thread.sleep(10);
        }
        catch(InterruptedException ex)
        {
          Thread.currentThread().interrupt();
          throw new IOException("Attesa del comando SSH interrotta", ex);
        }
      }

      return channel.getExitStatus();
    }
    catch(JSchException ex)
    {
      throw new IOException("Connessione SSH fallita verso " + host, ex);
    }
    finally
    {
      if(channel != null)
        channel.disconnect();
      if(session != null)
        session.disconnect();
    }
  }

  private Session openSession()
     throws JSchException
  {
    JschDebugLogger.installIfRequested();

    JSch jsch = new JSch();
    if(privateKey != null)
    {
      if(privateKeyPassphrase == null)
        jsch.addIdentity(privateKey.toString());
      else
        jsch.addIdentity(privateKey.toString(), privateKeyPassphrase);
    }
    if(knownHosts != null)
      jsch.setKnownHosts(knownHosts.toString());

    Session session = jsch.getSession(username, host, port);
    if(password != null)
      session.setPassword(password);
    session.setConfig("StrictHostKeyChecking", strictHostKeyChecking ? "yes" : "no");
    session.connect();
    return session;
  }

  private static void copy(InputStream input, OutputStream output)
     throws IOException
  {
    byte[] buffer = new byte[BUFFER_SIZE];
    int count;
    while((count = input.read(buffer)) != -1)
      output.write(buffer, 0, count);
  }
}
