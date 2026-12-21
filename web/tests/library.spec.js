import { test, expect } from '@playwright/test';
test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('index-guide-seen', '1'));
});
test('create, rate, save and restore a library', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'Add entry' }).click();
  await page.getByLabel('Title', { exact: true }).fill('Test game');
  await page.getByRole('button', { name: '8', exact: true }).click();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Test game')).toBeVisible();
  await page.reload();
  await page.getByText('Test game').click();
  await expect(page.getByRole('button', { name: '8', exact: true })).toHaveClass(/on/);
  await page.getByRole('dialog').getByRole('button', { name: '☆ Save' }).click();
  await expect(page.getByRole('dialog').getByRole('button', { name: '★ Saved' })).toBeVisible();
  await page.getByRole('button', { name: 'Close' }).click();
  await page.getByRole('button', { name: 'Profile' }).click();
  const dl = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Export library' }).click();
  expect((await dl).suggestedFilename()).toBe('INDEX_IT.zip');
});
test('mobile layout and category switching', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 740 });
  await page.goto('/');
  await page.getByRole('button', { name: 'Movies', exact: true }).click();
  await expect(page.locator('.hero h2')).toHaveText('My movies');
  await page.getByRole('button', { name: 'Add entry' }).click();
  await expect(page.getByLabel('Category')).toHaveValue('MOVIE');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
});
test('restore exported ZIP after deleting an entry', async ({ page }, testInfo) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'Add entry' }).click();
  await page.getByLabel('Title', { exact: true }).fill('Archive test');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await page.getByRole('button', { name: 'Profile' }).click();
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Export library' }).click();
  const file = await download,
    path = testInfo.outputPath('backup.zip');
  await file.saveAs(path);
  await page.getByRole('button', { name: 'Close' }).click();
  await page.getByText('Archive test').click();
  page.once('dialog', (d) => d.accept());
  await page.getByRole('button', { name: 'Delete', exact: true }).click();
  await page.getByRole('button', { name: 'Profile' }).click();
  page.once('dialog', (d) => d.accept());
  await page.locator('#import').setInputFiles(path);
  await expect(page.getByText('Archive test')).toBeVisible();
});

test('filter, edit, draw, flip, restore after refresh', async ({ page }) => {
  await page.goto('/');
  await page.locator('.counter').click();
  await page.locator('[data-act=stage][data-value=ACTIVE]').click();
  await expect(page.locator('.card')).toHaveCount(2);
  await page.locator('.card').first().click();
  await page.locator('#description').fill('First\nSecond');
  await page.click('[data-act=edit]');
  await expect(page.locator('[name=description]')).toHaveValue('First\nSecond');
  await page.fill('[name=title]', 'Control 2');
  await page.click('#entry-form button[type=submit]');
  await page.getByText('Control 2').click();
  await page.click('[data-act=draw]');
  await page.click('#paint');
  await page.click('[data-act=undo]');
  await page.click('[data-act=redo]');
  await page.click('[data-act=draw-save]');
  await page.click('[data-act=flip]');
  await expect(page.locator('.showcase img')).toHaveAttribute('src', /^data:image\/png/);
  await page.reload();
  await expect(page.locator('.card')).toHaveCount(2);
  await page.click('[data-act=drawn]');
  await expect(page.locator('.card img')).toHaveCount(1);
});
test('mobile portrait and desktop resize keep the library usable', async ({ page }) => {
  await page.goto('/');
  for (const width of [320, 390, 820, 1440]) {
    await page.setViewportSize({ width, height: 740 });
    await expect(page.locator('.fab')).toBeInViewport();
    await expect
      .poll(() =>
        page.locator('.grid').evaluate((el) => getComputedStyle(el).gridTemplateColumns.split(' ').length),
      )
      .toBe(width === 320 ? 2 : width === 390 ? 3 : width === 820 ? 4 : 6);
  }
  await page.click('[data-act=zoom-in]');
  await expect(page.locator('.grid')).toHaveCSS('--cols', '5');
  await page.click('[data-act=layout]');
  await expect(page.locator('.list .score i')).toHaveCount(60);
});

test('wheel retains original date, then updates after selection', async ({ page }) => {
  await page.goto('/');
  await page.click('.fab');
  const date = page.locator('[name=finishedOn]');
  await date.fill('2024-02-29');
  await date.click();
  await page.click('.wheel .primary');
  await expect(date).toHaveValue('2024-02-29');
  await date.click();
  await page.locator('.roller').last().getByText('2025', { exact: true }).click();
  await page.waitForTimeout(500);
  await page.click('.wheel .primary');
  await expect(date).toHaveValue('2025-02-28');
});
test('switching a theme must preserve the active library and settings', async ({ page }) => {
  await page.goto('/');
  await page.click('[data-id="BOOK"]');
  await page.click('.profile');
  await page.selectOption('#theme', 'glass');
  await page.click('[data-value=Dark]');
  await page.reload();
  await expect(page.locator('html')).toHaveClass('dark glass');
  await expect(page.locator('.card')).toHaveCount(4);
  await page.click('.counter');
  await page.fill('#search', 'Solaris');
  await page.keyboard.press('Enter');
  await expect(page.locator('.card')).toHaveCount(1);
});

test('existing browser library keeps records, notes and custom lists without samples', async ({ page }) => {
  await page.addInitScript(() => {
    const open = indexedDB.open('index-it', 1);
    open.onupgradeneeded = () => {
      const store = open.result.createObjectStore('data');
      store.put(
        {
          state: {
            categories: [{ id: 'user/test', label: 'Personal', icon: 'WAVE', createdAt: 0 }],
            entries: [
              {
                id: '1812345000999888222',
                kind: 'CUSTOM',
                categoryId: 'user/test',
                stage: 'DONE',
                title: 'Old entry',
                description: 'Prior notes',
                rating: 9,
                favorite: true,
                year: 2010,
              },
            ],
          },
          prefs: { category: 'user/test', theme: 'blocks' },
        },
        'library',
      );
    };
  });
  await page.goto('/');
  await expect(page.locator('.card')).toHaveCount(1);
  await page.click('.card');
  await expect(page.locator('#description')).toHaveValue('Prior notes');
  await page.click('[data-act=close]');
  await page.reload();
  await expect(page.locator('.hero h2')).toHaveText('Personal');
  await expect(page.locator('.card')).toHaveCount(1);
});
test('cinema, filtered image export and category switch', async ({ page }) => {
  await page.goto('/');
  await page.click('[data-act=favorites]');
  await expect(page.locator('.card')).toHaveCount(1);
  const download = page.waitForEvent('download');
  await page.click('.logo');
  expect((await download).suggestedFilename()).toBe('INDEX_IT-library.png');
  await page.click('[data-act=favorites]');
  for (let n = 0; n < 5; n++) await page.click('[data-act=zoom-in]');
  await expect(page.locator('.cinema .card')).toHaveCount(6);
  await page.click('[data-act=shuffle]');
  await page.click('[data-act=zoom-out]');
  await expect(page.locator('.grid')).toHaveCSS('--cols', '2');
});
