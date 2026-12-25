from pathlib import Path
import unittest
ROOT=Path(__file__).resolve().parents[1]
class BeginnerFeatures(unittest.TestCase):
 def test_beginner_ai(self):
  s=(ROOT/'app/src/main/assets/index.html').read_text()
  for token in ('CEFR A1','简单英文：','中文辅助：','parseAIJson(r)','max_tokens:maxTokens','Never invent a replacement'):
   self.assertIn(token,s)
 def test_file_filter(self):
  s=(ROOT/'app/src/main/java/com/example/reader/MainActivity.java').read_text()
  self.assertIn('Intent.EXTRA_MIME_TYPES',s)
  self.assertIn('application/epub+zip',s)
  self.assertIn('text/plain',s)
  self.assertNotIn('"application/octet-stream"',s)
