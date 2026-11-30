package org.commonlib5.ssl;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.commonlib5.utils.LongOperListener;
import org.commonlib5.utils.LongOperListenerDouble;
import org.commonlib5.utils.Pair;

/**
 * Client SCP basato su JSch.
 *
 * <p>
 * Il client apre una nuova connessione per ogni trasferimento. Il controllo
 * delle chiavi host resta abilitato per impostazione predefinita.
 * </p>
 */
public final class ScpClient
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

  public ScpClient(String host, String username, String password)
  {
    this(host, DEFAULT_PORT, username, password, null, null);
  }

  public ScpClient(String host, String username, Path privateKey)
  {
    this(host, DEFAULT_PORT, username, null, privateKey, null);
  }

  public ScpClient(String host, int port, String username, String password)
  {
    this(host, port, username, password, null, null);
  }

  public ScpClient(String host, int port, String username, Path privateKey)
  {
    this(host, port, username, null, privateKey, null);
  }

  public ScpClient(String host, int port, String username, Path privateKey, String privateKeyPassphrase)
  {
    this(host, port, username, null, privateKey, privateKeyPassphrase);
  }

  private ScpClient(String host, int port, String username, String password, Path privateKey, String privateKeyPassphrase)
  {
    if (host == null || host.isBlank())
      throw new IllegalArgumentException("Host obbligatorio");
    if (username == null || username.isBlank())
      throw new IllegalArgumentException("Username obbligatorio");
    if (password == null && privateKey == null)
      throw new IllegalArgumentException("Specificare password o chiave privata");
    if (password != null && privateKey != null)
      throw new IllegalArgumentException("Specificare una sola modalità di autenticazione");
    if (port < 1 || port > 65535)
      throw new IllegalArgumentException("Porta non valida: " + port);

    if (privateKey != null && !Files.isReadable(privateKey))
      throw new IllegalArgumentException("Il file chiave privata " + privateKey + " non è leggibile.");

    this.host = host;
    this.port = port;
    this.username = username;
    this.password = password;
    this.privateKey = privateKey;
    this.privateKeyPassphrase = privateKeyPassphrase;
  }

  public ScpClient(String hostAndUsername, Path privateKey)
  {
    this(hostAndUsername, privateKey, null);
  }

  public ScpClient(String userAtHost, Path privateKey, String privateKeyPassphrase)
  {
    if (userAtHost == null || userAtHost.isBlank())
      throw new IllegalArgumentException("hostAndUsername obbligatorio");

    if (privateKey != null && !Files.isReadable(privateKey))
      throw new IllegalArgumentException("Il file chiave privata " + privateKey + " non è leggibile.");

    String[] ss = userAtHost.split("\\@");
    if (ss.length < 2)
      throw new IllegalArgumentException("il nome server deve essere nella forma utente@server");

    this.host = ss[1];
    this.port = DEFAULT_PORT;
    this.username = ss[0];
    this.password = null;
    this.privateKey = privateKey;
    this.privateKeyPassphrase = privateKeyPassphrase;
  }

  /** Imposta il file known_hosts usato per verificare la chiave del server. */
  public ScpClient knownHosts(Path knownHosts)
  {
    this.knownHosts = knownHosts;
    return this;
  }

  /** Disabilita il controllo della chiave host solo per scenari controllati. */
  public ScpClient strictHostKeyChecking(boolean enabled)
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
  public ScpClient ignoreKnownHosts(boolean ignore)
  {
    this.strictHostKeyChecking = !ignore;
    return this;
  }

  public void upload(Path localFile, String remoteFile)
    throws IOException
  {
    upload(localFile, remoteFile, null);
  }

  public void upload(Path localFile, String remoteFile, LongOperListener lol)
    throws IOException
  {
    upload(localFile, remoteFile, lol, false);
  }

  /**
   * Carica con suffisso .upload-tmp e rinomina solo dopo la conferma del server.
   */
  public void uploadSecure(Path localFile, String remoteFile)
    throws IOException
  {
    uploadSecure(localFile, remoteFile, null);
  }

  public void uploadSecure(Path localFile, String remoteFile, LongOperListener lol)
    throws IOException
  {
    upload(localFile, remoteFile, lol, true);
  }

  public void upload(Path localFile, String remoteFile, LongOperListener lol, boolean secure)
    throws IOException
  {
    if (localFile == null || !Files.isRegularFile(localFile))
      throw new IOException("File locale non trovato: " + localFile);
    if (remoteFile == null || remoteFile.isBlank())
      throw new IllegalArgumentException("Percorso remoto obbligatorio");
    if (secure && remoteFile.endsWith("/"))
      throw new IllegalArgumentException("Il percorso remoto deve identificare un file: " + remoteFile);

    long size = Files.size(localFile);
    String uploadFile = secure ? remoteFile + ".upload-tmp" : remoteFile;

    Session session = null;
    ChannelExec channel = null;
    try
    {
      session = openSession();
      Pair<ChannelExec, InputStream> pChannel = openChannel(session, "scp -t " + quote(uploadFile));
      channel = pChannel.first;

      try (InputStream input = new BufferedInputStream(Files.newInputStream(localFile));
        OutputStream output = new BufferedOutputStream(channel.getOutputStream()))
      {
        checkAck(pChannel.second);
        send(output, "C0644 " + Files.size(localFile) + " "
          + (secure ? fileName(uploadFile) : localFile.getFileName()) + "\n");
        checkAck(pChannel.second);
        copy(input, output, size, lol);
        output.write(0);
        output.flush();
        checkAck(pChannel.second);
      }
      if (secure)
      {
        channel.disconnect();
        renameRemoteFile(session, uploadFile, remoteFile);
      }
    }
    catch (JSchException ex)
    {
      throw new IOException("Connessione SCP fallita verso " + host, ex);
    }
    finally
    {
      disconnect(channel, session);
    }
  }

  /**
   * Carica più file nella directory remota mantenendo il nome locale.
   *
   * @param localFiles      file locali da trasferire
   * @param remoteDirectory directory di destinazione sul server
   */
  public void upload(List<Path> localFiles, String remoteDirectory)
    throws IOException
  {
    if (localFiles == null)
      throw new IllegalArgumentException("Lista dei file obbligatoria");
    if (remoteDirectory == null || remoteDirectory.isBlank())
      throw new IllegalArgumentException("Directory remota obbligatoria");

    for (Path localFile : localFiles)
    {
      if (localFile == null || !Files.isRegularFile(localFile))
        throw new IOException("File locale non trovato: " + localFile);
    }

    String separator = remoteDirectory.endsWith("/") ? "" : "/";
    for (Path localFile : localFiles)
      upload(localFile, remoteDirectory + separator + localFile.getFileName());
  }

  /**
   * Carica ricorsivamente una directory nella destinazione remota.
   *
   * <p>
   * La directory locale viene ricreata dentro {@code remoteDirectory}, come
   * nel comando {@code scp -r directory destinazione}.
   * </p>
   */
  public void uploadDirectory(Path localDirectory, String remoteDirectory)
    throws IOException
  {
    uploadDirectory(localDirectory, remoteDirectory, null);
  }

  public void uploadDirectory(Path localDirectory, String remoteDirectory, LongOperListenerDouble lol)
    throws IOException
  {
    if (localDirectory == null || !Files.isDirectory(localDirectory))
      throw new IOException("Directory locale non trovata: " + localDirectory);
    if (remoteDirectory == null || remoteDirectory.isBlank())
      throw new IllegalArgumentException("Directory remota obbligatoria");

    Session session = null;
    ChannelExec channel = null;
    try
    {
      session = openSession();
      Pair<ChannelExec, InputStream> pChannel = openChannel(session, "scp -t -r " + quote(remoteDirectory));
      channel = pChannel.first;

      try (InputStream input = new BufferedInputStream(pChannel.second);
        OutputStream output = new BufferedOutputStream(channel.getOutputStream()))
      {
        checkAck(input);
        sendDirectory(localDirectory, input, output, lol);
      }
    }
    catch (JSchException ex)
    {
      throw new IOException("Connessione SCP fallita verso " + host, ex);
    }
    finally
    {
      disconnect(channel, session);
    }
  }

  public void download(String remoteFile, Path localFile)
    throws IOException
  {
    download(remoteFile, localFile, null);
  }

  public void download(String remoteFile, Path localFile, LongOperListener lol)
    throws IOException
  {
    if (remoteFile == null || remoteFile.isBlank())
      throw new IllegalArgumentException("Percorso remoto obbligatorio");
    if (localFile == null)
      throw new IllegalArgumentException("File locale obbligatorio");

    Session session = null;
    ChannelExec channel = null;
    Path temporaryFile = localFile.resolveSibling(localFile.getFileName() + ".part");

    try
    {
      session = openSession();
      Pair<ChannelExec, InputStream> pChannel = openChannel(session, "scp -f " + quote(remoteFile));
      channel = pChannel.first;

      try (InputStream input = new BufferedInputStream(pChannel.second);
        OutputStream output = new BufferedOutputStream(Files.newOutputStream(temporaryFile)))
      {
        OutputStream channelOutput = channel.getOutputStream();
        channelOutput.write(0);
        channelOutput.flush();

        String header = readHeader(input);
        long size = parseSize(header);
        channelOutput.write(0);
        channelOutput.flush();
        copy(input, output, size, lol);
        output.flush();
        checkAck(input);
        channelOutput.write(0);
        channelOutput.flush();
      }

      Files.move(temporaryFile, localFile,
        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    catch (JSchException ex)
    {
      deleteQuietly(temporaryFile);
      throw new IOException("Connessione SCP fallita verso " + host, ex);
    }
    catch (IOException | RuntimeException ex)
    {
      deleteQuietly(temporaryFile);
      throw ex;
    }
    finally
    {
      disconnect(channel, session);
    }
  }

  /**
   * Scarica più file nella directory locale mantenendo il nome remoto.
   *
   * @param remoteFiles    file remoti da trasferire
   * @param localDirectory directory locale di destinazione
   */
  public void download(List<String> remoteFiles, Path localDirectory)
    throws IOException
  {
    download(remoteFiles, localDirectory, null);
  }

  /**
   * Scarica più file nella directory locale mantenendo il nome remoto.
   *
   * @param remoteFiles    file remoti da trasferire
   * @param localDirectory directory locale di destinazione
   */
  public void download(List<String> remoteFiles, Path localDirectory, LongOperListenerDouble lol)
    throws IOException
  {
    if (remoteFiles == null)
      throw new IllegalArgumentException("Lista dei file obbligatoria");
    if (localDirectory == null)
      throw new IllegalArgumentException("Directory locale obbligatoria");

    Files.createDirectories(localDirectory);
    if (!Files.isDirectory(localDirectory))
      throw new IOException("La destinazione non è una directory: " + localDirectory);

    for (String remoteFile : remoteFiles)
    {
      if (remoteFile == null || remoteFile.isBlank())
        throw new IllegalArgumentException("Percorso remoto obbligatorio");
      String fileName = fileName(remoteFile);
      if (lol != null)
        lol.displaySubOperation(fileName);
      download(remoteFile, localDirectory.resolve(fileName), lol);
    }
  }

  /**
   * Scarica ricorsivamente una directory nella destinazione locale.
   *
   * <p>
   * La directory remota viene ricreata dentro {@code localDirectory}, come
   * nel comando {@code scp -r directory destinazione}.
   * </p>
   */
  public void downloadDirectory(String remoteDirectory, Path localDirectory)
    throws IOException
  {
    downloadDirectory(remoteDirectory, localDirectory, null);
  }

  public void downloadDirectory(String remoteDirectory, Path localDirectory, LongOperListenerDouble lol)
    throws IOException
  {
    if (remoteDirectory == null || remoteDirectory.isBlank())
      throw new IllegalArgumentException("Directory remota obbligatoria");
    if (localDirectory == null)
      throw new IllegalArgumentException("Directory locale obbligatoria");

    Files.createDirectories(localDirectory);
    if (!Files.isDirectory(localDirectory))
      throw new IOException("La destinazione non è una directory: " + localDirectory);

    Session session = null;
    ChannelExec channel = null;
    try
    {
      session = openSession();
      Pair<ChannelExec, InputStream> pChannel = openChannel(session, "scp -f -r " + quote(remoteDirectory));
      channel = pChannel.first;

      try (InputStream input = new BufferedInputStream(pChannel.second);
        OutputStream output = new BufferedOutputStream(channel.getOutputStream()))
      {
        output.write(0);
        output.flush();
        receiveDirectory(input, output, localDirectory, lol);
      }
    }
    catch (JSchException ex)
    {
      throw new IOException("Connessione SCP fallita verso " + host, ex);
    }
    finally
    {
      disconnect(channel, session);
    }
  }

  private Session openSession()
    throws JSchException
  {
    JschDebugLogger.installIfRequested();

    JSch jsch = new JSch();
    if (privateKey != null)
    {
      if (privateKeyPassphrase == null)
        jsch.addIdentity(privateKey.toString());
      else
        jsch.addIdentity(privateKey.toString(), privateKeyPassphrase);
    }
    if (knownHosts != null)
      jsch.setKnownHosts(knownHosts.toString());

    Session session = jsch.getSession(username, host, port);
    if (password != null)
      session.setPassword(password);
    session.setConfig("StrictHostKeyChecking", strictHostKeyChecking ? "yes" : "no");
    session.connect();
    return session;
  }

  private static Pair<ChannelExec, InputStream> openChannel(Session session,
    String command)
    throws JSchException, IOException
  {
    ChannelExec channel = (ChannelExec) session.openChannel("exec");
    channel.setCommand(command);
    InputStream chStream = channel.getInputStream();
    channel.connect();
    return new Pair<>(channel, chStream);
  }

  private static String quote(String value)
  {
    return "'" + value.replace("'", "'\\''") + "'";
  }

  /**
   * Rinomina o sposta un file sul server.
   * 
   * @param source      path del file originale da spostare
   * @param destination path del file desiderata
   */
  public void renameRemoteFile(String source, String destination)
    throws IOException
  {
    if (source == null || source.isBlank())
      throw new IllegalArgumentException("Percorso origine obbligatorio");
    if (destination == null || destination.isBlank())
      throw new IllegalArgumentException("Percorso destinazione obbligatorio");

    Session session = null;
    try
    {
      session = openSession();
      renameRemoteFile(session, source, destination);
    }
    catch (JSchException ex)
    {
      throw new IOException("Connessione SCP fallita verso " + host, ex);
    }
    finally
    {
      if (session != null)
        session.disconnect();
    }
  }

  private static void renameRemoteFile(Session session, String source, String destination)
    throws JSchException, IOException
  {
    ChannelExec channel = (ChannelExec) session.openChannel("exec");
    ByteArrayOutputStream errors = new ByteArrayOutputStream();
    try
    {
      channel.setCommand("mv -fT -- " + quote(source) + " " + quote(destination));
      channel.setErrStream(errors);
      try (InputStream input = channel.getInputStream())
      {
        channel.connect();
        input.transferTo(OutputStream.nullOutputStream());
        while (!channel.isClosed())
        {
          try
          {
            Thread.sleep(10);
          }
          catch (InterruptedException ex)
          {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Rinomina remota interrotta");
          }
        }
        if (channel.getExitStatus() != 0)
          throw new IOException("Rinomina remota fallita: " + errors.toString(StandardCharsets.UTF_8));
      }
    }
    finally
    {
      channel.disconnect();
    }
  }

  private static String fileName(String remoteFile)
  {
    String normalized = remoteFile;
    while (normalized.endsWith("/") && normalized.length() > 1)
      normalized = normalized.substring(0, normalized.length() - 1);

    int separator = normalized.lastIndexOf('/');
    String fileName = normalized.substring(separator + 1);
    if (fileName.isBlank() || ".".equals(fileName) || "..".equals(fileName))
      throw new IllegalArgumentException("Il percorso remoto non identifica un file: " + remoteFile);
    return fileName;
  }

  private static void sendDirectory(Path directory, InputStream input, OutputStream output,
    LongOperListenerDouble lol)
    throws IOException
  {
    send(output, "D0755 0 " + directory.getFileName() + "\n");
    checkAck(input);

    try (var children = Files.list(directory))
    {
      for (Path child : (Iterable<Path>) children::iterator)
      {
        if (Files.isDirectory(child))
        {
          sendDirectory(child, input, output, lol);
        }
        else if (Files.isRegularFile(child))
        {
          if (lol != null)
            lol.displaySubOperation(child.toString());
          sendFile(child, input, output, lol);
        }
      }
    }

    send(output, "E\n");
    checkAck(input);
  }

  private static void sendFile(Path file, InputStream input, OutputStream output, LongOperListener lol)
    throws IOException
  {
    send(output, "C0644 " + Files.size(file) + " " + file.getFileName() + "\n");
    checkAck(input);
    long size = Files.size(file);

    try (InputStream fileInput = new BufferedInputStream(Files.newInputStream(file)))
    {
      copy(fileInput, output, size, lol);
    }

    output.write(0);
    output.flush();
    checkAck(input);
  }

  private static void receiveDirectory(InputStream input, OutputStream output, Path localDirectory, LongOperListenerDouble lol)
    throws IOException
  {
    int response;
    while ((response = input.read()) >= 0)
    {
      if (response == 'D')
      {
        String header = readLine(input);
        String directoryName = parseName(header);
        validateEntryName(directoryName);
        Path directory = localDirectory.resolve(directoryName);
        Files.createDirectories(directory);
        output.write(0);
        output.flush();
        receiveDirectory(input, output, directory, lol);
      }
      else if (response == 'C')
      {
        String header = readLine(input);
        String fileName = parseName(header);
        long size = parseSize(header);
        validateEntryName(fileName);
        Path file = localDirectory.resolve(fileName);
        Path temporaryFile = file.resolveSibling(file.getFileName() + ".part");

        if (lol != null)
          lol.displaySubOperation(file.toString());

        try (OutputStream fileOutput = new BufferedOutputStream(Files.newOutputStream(temporaryFile)))
        {
          output.write(0);
          output.flush();
          copy(input, fileOutput, size, lol);
        }

        checkAck(input);
        Files.move(temporaryFile, file,
          java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        output.write(0);
        output.flush();
      }
      else if (response == 'T')
      {
        readLine(input);
        output.write(0);
        output.flush();
      }
      else if (response == 'E')
      {
        readLine(input);
        output.write(0);
        output.flush();
        return;
      }
      else
      {
        checkAck(response, input);
      }
    }

    throw new EOFException("Connessione SCP chiusa durante il download della directory");
  }

  private static String readLine(InputStream input)
    throws IOException
  {
    StringBuilder line = new StringBuilder();
    int value;
    while ((value = input.read()) != '\n')
    {
      if (value < 0)
        throw new EOFException("Risposta SCP incompleta");
      line.append((char) value);
    }
    return line.toString();
  }

  private static String parseName(String header)
    throws IOException
  {
    String[] fields = header.split(" ", 3);
    if (fields.length < 3 || fields[2].isBlank())
      throw new IOException("Header SCP non valido: " + header);
    return fields[2];
  }

  private static void validateEntryName(String name)
    throws IOException
  {
    if (name.isBlank() || ".".equals(name) || "..".equals(name)
      || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0)
      throw new IOException("Nome file SCP non valido: " + name);
  }

  private static void send(OutputStream output, String value)
    throws IOException
  {
    output.write(value.getBytes(StandardCharsets.UTF_8));
    output.flush();
  }

  private static void copy(InputStream input, OutputStream output, long size, LongOperListener lol)
    throws IOException
  {
    byte[] buffer = new byte[BUFFER_SIZE];
    long remaining = size, copied = 0;

    if (lol != null)
      lol.resetUI();

    while (remaining > 0)
    {
      int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
      if (count < 0)
        throw new EOFException("Trasferimento SCP incompleto");
      output.write(buffer, 0, count);
      remaining -= count;
      copied += count;

      if (lol != null)
        if (!lol.updateUI(copied, size))
          throw new InterruptedIOException("Trasferimento SCP annullato");
    }

    if (lol != null)
      lol.completeUI(size);
  }

  private static String readHeader(InputStream input)
    throws IOException
  {
    int response = input.read();
    if (response != 'C')
    {
      checkAck(response, input);
      throw new IOException("Risposta SCP inattesa: " + response);
    }
    StringBuilder header = new StringBuilder();
    int value;
    while ((value = input.read()) != '\n')
    {
      if (value < 0)
        throw new EOFException("Header SCP incompleto");
      header.append((char) value);
    }
    return header.toString();
  }

  private static long parseSize(String header)
    throws IOException
  {
    String[] fields = header.split(" ", 3);
    if (fields.length < 3)
      throw new IOException("Header SCP non valido: " + header);
    try
    {
      return Long.parseLong(fields[1]);
    }
    catch (NumberFormatException ex)
    {
      throw new IOException("Dimensione SCP non valida: " + fields[1], ex);
    }
  }

  private static void checkAck(InputStream input)
    throws IOException
  {
    checkAck(input.read(), input);
  }

  private static void checkAck(int response, InputStream input)
    throws IOException
  {
    if (response == 0)
      return;
    if (response < 0)
      throw new EOFException("Connessione SCP chiusa dal server");

    StringBuilder message = new StringBuilder();
    int value;
    while ((value = input.read()) != '\n' && value >= 0)
      message.append((char) value);
    throw new IOException("Errore SCP (" + response + "): " + message);
  }

  private static void disconnect(ChannelExec channel, Session session)
  {
    if (channel != null)
      channel.disconnect();
    if (session != null)
      session.disconnect();
  }

  private static void deleteQuietly(Path file)
  {
    try
    {
      Files.deleteIfExists(file);
    }
    catch (IOException ignored)
    {
      // Il fallimento della pulizia non deve nascondere l'errore di trasferimento.
    }
  }
}
