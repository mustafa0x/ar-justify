import { chromium } from 'playwright'

const browser = await chromium.launch({
  headless: true,
  args: ['--use-mock-keychain', '--password-store=basic', '--allow-file-access-from-files'],
})
try {
  const page = await browser.newPage()
  for (const name of ['dom-regressions.html', 'dom-rollback.html']) {
    const errors = []
    const on_error = error => errors.push(error.message)
    page.on('pageerror', on_error)
    try {
      await page.goto(new URL(`../test/${name}`, import.meta.url).href)
      const result = await page.locator('output').filter({ hasText: /^(PASS|FAIL\b)/ }).textContent({ timeout: 5000 })
      if (result !== 'PASS') errors.push(result)
    } catch (error) {
      errors.push(error.message)
    } finally {
      page.off('pageerror', on_error)
    }
    console.log(`${name}: ${errors.length ? errors.join('\n') : 'PASS'}`)
    if (errors.length) process.exitCode = 1
  }
} finally {
  await browser.close()
}
