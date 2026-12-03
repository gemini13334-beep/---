using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;

namespace OneMore.Core
{
    public sealed class RunCheckpointStore
    {
        public const int MaxBytes = 4 * 1024 * 1024;
        private static readonly UTF8Encoding StrictUtf8 = new UTF8Encoding(false, true);
        private readonly string path;
        public RunCheckpointStore(string path) { this.path = path; }

        public IEnumerable<string> ReadCandidates()
        {
            string main = ReadOne(path);
            if (main != null) yield return main;
            string previous = ReadOne(path + ".backup");
            if (previous != null) yield return previous;
        }

        private static string Digest(byte[] data)
        {
            using var sha = SHA256.Create();
            return Convert.ToBase64String(sha.ComputeHash(data));
        }

        private static string ReadOne(string name)
        {
            try
            {
                using var stream = File.OpenRead(name);
                if (stream.Length <= 45 || stream.Length > MaxBytes + 45) return null;
                using var reader = new StreamReader(stream, StrictUtf8, false);
                string checksum = reader.ReadLine();
                string text = reader.ReadToEnd();
                return checksum != null && text.Length > 0 &&
                    string.Equals(checksum, Digest(StrictUtf8.GetBytes(text)), StringComparison.Ordinal) ? text : null;
            }
            catch (IOException) { return null; }
            catch (UnauthorizedAccessException) { return null; }
            catch (DecoderFallbackException) { return null; }
        }

        public bool Write(string text, bool preserveBackup = false)
        {
            if (string.IsNullOrEmpty(text)) return false;
            byte[] bytes = StrictUtf8.GetBytes(text);
            if (bytes.Length > MaxBytes) return false;
            byte[] checksum = StrictUtf8.GetBytes(Digest(bytes) + "\n");
            string temporary = path + ".tmp";
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path)));
                using (var file = new FileStream(temporary, FileMode.Create, FileAccess.Write, FileShare.None))
                {
                    file.Write(checksum, 0, checksum.Length);
                    file.Write(bytes, 0, bytes.Length);
                    file.Flush(true);
                }
                if (File.Exists(path))
                {
                    // A valid checksum does not guarantee that the primary can restore the run.
                    string backup = preserveBackup || ReadOne(path) == null ? null : path + ".backup";
                    File.Replace(temporary, path, backup);
                }
                else File.Move(temporary, path);
                return true;
            }
            catch (IOException) { return false; }
            catch (UnauthorizedAccessException) { return false; }
        }

        public bool Clear()
        {
            try
            {
                File.Delete(path + ".backup");
                File.Delete(path + ".tmp");
                File.Delete(path);
                return true;
            }
            catch (IOException) { return false; }
            catch (UnauthorizedAccessException) { return false; }
        }
    }
}
